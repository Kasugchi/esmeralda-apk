package cc.crove.esmeralda

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat

/**
 * Servicio en primer plano mientras el juego está abierto: con él Android no mata el proceso
 * en segundo plano. Notificación fija «Esmeralda en marcha» con botón «Cerrar».
 */
class ServicioJuego : Service() {

    private val principal = Handler(Looper.getMainLooper())
    // Si entretanto se ha vuelto a abrir la app (hay alCerrar y no se está guardando), sigue.
    private val paraYa = Runnable { if (alCerrar == null || guardandoAlCerrar) stopSelf() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACCION_CERRAR) {
            val cerrar = alCerrar
            if (cerrar != null) {
                cerrar() // la Activity sube la partida y luego para el servicio
            } else {
                stopSelf()
            }
            return START_NOT_STICKY
        }
        enPrimerPlano()
        return START_NOT_STICKY
    }

    private fun enPrimerPlano() {
        creaCanales(this)
        val abrir = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val cerrar = PendingIntent.getService(
            this,
            1,
            Intent(this, ServicioJuego::class.java).setAction(ACCION_CERRAR),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notificacion = Notification.Builder(this, CANAL_JUEGO)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle(getString(R.string.notif_en_marcha))
            .setContentText(getString(R.string.notif_en_marcha_texto))
            .setContentIntent(abrir)
            .setOngoing(true)
            .setShowWhen(false)
            .addAction(
                Notification.Action.Builder(null, getString(R.string.notif_cerrar), cerrar).build(),
            )
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID_EN_MARCHA, notificacion, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(ID_EN_MARCHA, notificacion)
        }
    }

    /**
     * Quitada de recientes. Si había juego abierto, la Activity sube la partida antes de irse
     * (hasta 10 s) y luego para el servicio; esto puede llegar antes o después de su onDestroy,
     * así que aquí solo se deja una red de seguridad: parar a los [ESPERA_MAX_MS] como mucho.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (alCerrar != null || guardandoAlCerrar) {
            principal.postDelayed(paraYa, ESPERA_MAX_MS)
        } else {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        principal.removeCallbacks(paraYa)
        super.onDestroy()
    }

    companion object {
        const val ACCION_CERRAR = "cc.crove.esmeralda.CERRAR"
        const val CANAL_JUEGO = "juego"
        const val CANAL_AVISOS = "avisos"
        private const val ID_EN_MARCHA = 1
        private const val ID_AVISO_SUBIDA = 2
        private const val ESPERA_MAX_MS = 15_000L

        /** Lo pone MainActivity mientras existe: qué hacer al pulsar «Cerrar». */
        var alCerrar: (() -> Unit)? = null

        /** La Activity ya no está, pero su WebView sigue subiendo la partida antes de cerrar. */
        @Volatile
        var guardandoAlCerrar = false

        fun arranca(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, ServicioJuego::class.java))
        }

        fun para(ctx: Context) {
            ctx.stopService(Intent(ctx, ServicioJuego::class.java))
        }

        fun creaCanales(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(
                    CANAL_JUEGO,
                    ctx.getString(R.string.canal_juego),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { setShowBadge(false) },
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CANAL_AVISOS,
                    ctx.getString(R.string.canal_avisos),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }

        private fun puedeNotificar(ctx: Context): Boolean =
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

        /** Cambia la notificación fija a «Guardando la partida…» (sin botones) mientras se cierra. */
        fun muestraGuardando(ctx: Context) {
            if (!puedeNotificar(ctx)) return
            creaCanales(ctx)
            val n = Notification.Builder(ctx, CANAL_JUEGO)
                .setSmallIcon(R.drawable.ic_notificacion)
                .setContentTitle(ctx.getString(R.string.notif_guardando))
                .setContentText(ctx.getString(R.string.notif_guardando_texto))
                .setOngoing(true)
                .setShowWhen(false)
                .setProgress(0, 0, true)
                .build()
            ctx.getSystemService(NotificationManager::class.java)?.notify(ID_EN_MARCHA, n)
        }

        /** «Puede que la última partida no se subiera» (si hay permiso de notificaciones). */
        fun avisaSubidaDudosa(ctx: Context) {
            if (!puedeNotificar(ctx)) return
            creaCanales(ctx)
            val abrir = PendingIntent.getActivity(
                ctx,
                2,
                Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = Notification.Builder(ctx, CANAL_AVISOS)
                .setSmallIcon(R.drawable.ic_notificacion)
                .setContentTitle(ctx.getString(R.string.notif_subida_dudosa))
                .setContentText(ctx.getString(R.string.notif_subida_dudosa_texto))
                .setContentIntent(abrir)
                .setAutoCancel(true)
                .build()
            ctx.getSystemService(NotificationManager::class.java)?.notify(ID_AVISO_SUBIDA, n)
        }
    }
}
