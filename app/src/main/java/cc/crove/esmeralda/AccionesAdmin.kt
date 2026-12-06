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

/**
 * Notificación fija opcional «Acciones de admin» (Opciones → activar) con «Forzar incursión» y
 * «Abrir panel». Las acciones abren la app, que pide confirmación antes de llamar a la API.
 */
object AccionesAdmin {
    const val ACCION_FORZAR_INCURSION = "cc.crove.esmeralda.FORZAR_INCURSION"
    private const val CANAL = "acciones_admin"
    private const val ID = 3

    fun muestra(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CANAL, ctx.getString(R.string.canal_acciones_admin), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) },
        )
        val forzar = PendingIntent.getActivity(
            ctx,
            10,
            Intent(ctx, MainActivity::class.java).setAction(ACCION_FORZAR_INCURSION)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val panel = PendingIntent.getActivity(
            ctx,
            11,
            Intent(ctx, AdminActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle(ctx.getString(R.string.acciones_admin_titulo))
            .setContentText(ctx.getString(R.string.acciones_admin_texto))
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(panel)
            .addAction(Notification.Action.Builder(null, ctx.getString(R.string.acciones_forzar_incursion), forzar).build())
            .addAction(Notification.Action.Builder(null, ctx.getString(R.string.acciones_abrir_panel), panel).build())
            .build()
        nm.notify(ID, n)
    }

    fun quita(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java)?.cancel(ID)
    }
}
