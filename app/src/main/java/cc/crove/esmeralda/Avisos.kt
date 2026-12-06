package cc.crove.esmeralda

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Avisos del juego por Firebase Cloud Messaging. Si la APK se compiló sin `google-services.json`
 * (secreto GOOGLE_SERVICES_JSON ausente), Firebase no se inicia y todo esto no hace nada.
 */
object Avisos {
    const val EXTRA_ABRIR = "cc.crove.esmeralda.ABRIR"
    private const val PREFS = "avisos"
    private const val K_REGISTRADO = "registrado" // "<email>|<token>" ya enviado al servidor
    private const val K_ULTIMO = "ultimo"
    private val siguienteId = AtomicInteger((System.currentTimeMillis() % 100_000).toInt() + 1000)

    /** true si la APK lleva Firebase configurado y se ha iniciado. */
    fun activos(ctx: Context): Boolean =
        BuildConfig.HAY_FIREBASE && try {
            FirebaseApp.getApps(ctx).isNotEmpty()
        } catch (e: Exception) {
            false
        }

    fun creaCanales(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val nombres = mapOf(
            "regalos" to R.string.canal_regalos,
            "retos" to R.string.canal_retos,
            "incursiones" to R.string.canal_incursiones,
            "chat" to R.string.canal_chat,
            "admin" to R.string.canal_admin,
        )
        for (canal in ReglasAvisos.CANALES) {
            val nombre = ctx.getString(nombres.getValue(canal))
            nm.createNotificationChannel(NotificationChannel(canal, nombre, NotificationManager.IMPORTANCE_HIGH))
        }
    }

    fun muestra(ctx: Context, aviso: Aviso) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        creaCanales(ctx)
        val id = siguienteId.incrementAndGet()
        val abrir = Intent(ctx, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (aviso.abrir != null) abrir.putExtra(EXTRA_ABRIR, aviso.abrir)
        val pi = PendingIntent.getActivity(
            ctx,
            id,
            abrir,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(ctx, aviso.canal)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle(aviso.titulo)
            .setContentText(aviso.texto)
            .setStyle(Notification.BigTextStyle().bigText(aviso.texto))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java)?.notify(id, n)
    }

    /** Manda el token de FCM a `/api/app/fcm` (en segundo plano, con red). [forzar]: aunque ya se mandara. */
    fun registraToken(ctx: Context, forzar: Boolean) {
        if (!activos(ctx)) return
        val p = OneTimeWorkRequestBuilder<RegistroToken>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("forzar" to forzar))
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            "fcm-registro",
            if (forzar) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            p,
        )
    }

    fun estado(ctx: Context): String {
        if (!BuildConfig.HAY_FIREBASE) return "APK sin Firebase (falta el secreto GOOGLE_SERVICES_JSON)"
        if (!activos(ctx)) return "Firebase no se ha iniciado"
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_ULTIMO, null) ?: "token sin registrar"
    }

    internal fun apunta(ctx: Context, texto: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(K_ULTIMO, texto).apply()
    }

    internal fun registrado(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_REGISTRADO, null)

    internal fun marcaRegistrado(ctx: Context, valor: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(K_REGISTRADO, valor).apply()
    }
}

/** Recibe los avisos (mensajes `data`) y los tokens nuevos. */
class AvisosFcm : FirebaseMessagingService() {

    override fun onMessageReceived(mensaje: RemoteMessage) {
        val datos = HashMap(mensaje.data)
        // Por si el servidor manda también la parte `notification`
        mensaje.notification?.let { n ->
            if (datos["titulo"].isNullOrBlank()) n.title?.let { datos["titulo"] = it }
            if (datos["texto"].isNullOrBlank()) n.body?.let { datos["texto"] = it }
        }
        val aviso = ReglasAvisos.desdeDatos(datos) ?: return
        Avisos.muestra(this, aviso)
    }

    override fun onNewToken(token: String) {
        Avisos.registraToken(this, forzar = true)
    }
}

/**
 * Pide el token a Firebase y lo manda a `POST /api/app/fcm` con la cookie de Access.
 * Sin sesión válida o con la sesión caducada no reintenta: se volverá a intentar al abrir la app.
 */
class RegistroToken(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val ctx = applicationContext
        val sesion = AlmacenSesion(ctx).lee()
        if (sesion == null || !Sesion.valida(sesion, System.currentTimeMillis() / 1000)) {
            Avisos.apunta(ctx, "sin sesión: se registrará al abrir la app")
            return Result.success()
        }
        val token = try {
            Tasks.await(FirebaseMessaging.getInstance().token, 30, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Avisos.apunta(ctx, "no se pudo obtener el token: ${e.javaClass.simpleName}")
            return Result.retry()
        }
        val clave = "${sesion.email}|$token"
        if (!inputData.getBoolean("forzar", false) && Avisos.registrado(ctx) == clave) {
            return Result.success()
        }
        val json = "{\"token\":" + org.json.JSONObject.quote(token) + "}"
        return when (ApiJuego().envia("POST", "api/app/fcm", sesion.jwt, json)) {
            ApiJuego.Resultado.OK -> {
                Avisos.marcaRegistrado(ctx, clave)
                Avisos.apunta(ctx, "token registrado")
                Result.success()
            }
            ApiJuego.Resultado.SESION -> {
                Avisos.apunta(ctx, "sesión caducada: se registrará al abrir la app")
                Result.success()
            }
            ApiJuego.Resultado.RED -> {
                Avisos.apunta(ctx, "sin red: se reintentará")
                Result.retry()
            }
            ApiJuego.Resultado.RECHAZO -> {
                Avisos.apunta(ctx, "el servidor rechazó el token")
                Result.success()
            }
        }
    }
}
