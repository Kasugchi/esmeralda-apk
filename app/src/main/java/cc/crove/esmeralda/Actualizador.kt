package cc.crove.esmeralda

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Actualizar la app sin pasar por el navegador: mira la última Release pública de GitHub, descarga la APK a la caché
 * y se la da al instalador de Android (que pregunta «¿Actualizar?»: sin Google Play no se puede instalar sin preguntar).
 */
object Actualizador {
    private const val ARCHIVO = "actualizacion.apk"
    const val ACCION_RESULTADO = "cc.crove.esmeralda.ACTUALIZACION"

    /** La última Release, o null si no se puede saber (sin red, límite de la API…). */
    suspend fun ultima(): Actualizacion.Nueva? = withContext(Dispatchers.IO) {
        try {
            val c = (URL(Actualizacion.API_ULTIMA).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Esmeralda-Android")
            }
            try {
                if (c.responseCode != 200) null
                else Actualizacion.lee(c.inputStream.bufferedReader().use { it.readText() })
            } finally {
                c.disconnect()
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Descarga la APK (sigue las redirecciones de GitHub). progreso: 0-100, o -1 si no se sabe el tamaño. */
    suspend fun descarga(ctx: Context, url: String, progreso: (Int) -> Unit): File? = withContext(Dispatchers.IO) {
        val destino = File(ctx.cacheDir, ARCHIVO)
        try {
            var actual = URL(url)
            var c: HttpURLConnection
            var saltos = 0
            while (true) {
                c = (actual.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "Esmeralda-Android")
                }
                val code = c.responseCode
                if (code in 300..399 && saltos < 5) {
                    val loc = c.getHeaderField("Location") ?: return@withContext null
                    c.disconnect()
                    actual = URL(actual, loc)
                    if (actual.protocol != "https") return@withContext null
                    saltos++
                    continue
                }
                if (code != 200) {
                    c.disconnect()
                    return@withContext null
                }
                break
            }
            val total = c.contentLengthLong
            c.inputStream.use { ent ->
                destino.outputStream().use { sal ->
                    val buf = ByteArray(64 * 1024)
                    var leido = 0L
                    var ultimo = -2
                    while (true) {
                        val n = ent.read(buf)
                        if (n < 0) break
                        sal.write(buf, 0, n)
                        leido += n
                        val p = if (total > 0) (leido * 100 / total).toInt() else -1
                        if (p != ultimo) {
                            ultimo = p
                            withContext(Dispatchers.Main) { progreso(p) }
                        }
                    }
                }
            }
            c.disconnect()
            if (total > 0 && destino.length() != total) null else destino
        } catch (e: Exception) {
            destino.delete()
            null
        }
    }

    /** Pasa la APK al instalador de Android; el resultado llega a [ResultadoInstalacion]. */
    fun instala(ctx: Context, apk: File): Boolean = try {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            apk.inputStream().use { ent -> s.openWrite("esmeralda.apk", 0, apk.length()).use { sal -> ent.copyTo(sal); s.fsync(sal) } }
            val aviso = Intent(ctx, ResultadoInstalacion::class.java).setAction(ACCION_RESULTADO)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(ctx, id, aviso, flags).intentSender)
        }
        true
    } catch (e: Exception) {
        false
    }
}

/** Respuesta del instalador: si pide confirmación se abre su pantalla; si falla, se avisa. */
class ResultadoInstalacion : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmar = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirmar?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // la app se reinicia sola con la versión nueva
            PackageInstaller.STATUS_FAILURE_ABORTED -> Toast.makeText(ctx, R.string.actualizar_cancelado, Toast.LENGTH_LONG).show()
            else -> Toast.makeText(ctx, R.string.actualizar_fallo_instalar, Toast.LENGTH_LONG).show()
        }
    }
}
