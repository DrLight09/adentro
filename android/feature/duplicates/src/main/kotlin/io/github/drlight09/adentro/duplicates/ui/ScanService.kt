package io.github.drlight09.adentro.duplicates.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val CHANNEL = "analisis"
private const val ID = 1
private const val CANCEL = "cancelar"
private const val DONE_CHANNEL = "terminado"
private const val DONE_ID = 2

/** Aviso que queda en la barra hasta que se abra. Sin permiso de notificaciones, Android lo descarta. */
internal fun notifyDone(context: Context, title: String, text: String) {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(DONE_CHANNEL, "Análisis terminado", NotificationManager.IMPORTANCE_DEFAULT))
    val builder = Notification.Builder(context, DONE_CHANNEL)
        .setSmallIcon(R.drawable.ic_scan)
        .setContentTitle(title)
        .setContentText(text)
        .setAutoCancel(true)
    context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
        it.putExtra("abrir", "duplicados").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        builder.setContentIntent(
            PendingIntent.getActivity(context, 2, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
        )
    }
    manager.notify(DONE_ID, builder.build())
}

internal fun clearDone(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(DONE_ID)

/** Mantiene el análisis con la pantalla apagada o la app en segundo plano. */
class ScanService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Análisis", NotificationManager.IMPORTANCE_LOW))
        startForeground(ID, notification(Scanner.state.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (intent?.action == CANCEL) Scanner.cancel()
        if (lock == null) lock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "adentro:analisis")
            .apply { setReferenceCounted(false); acquire(6 * 60 * 60 * 1000L) }
        watcher?.cancel()
        watcher = scope.launch {
            while (Scanner.state.value.running) {
                manager.notify(ID, notification(Scanner.state.value))
                delay(1000)
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** Android 15 limita este tipo de servicio: al agotarse hay que parar. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Scanner.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        lock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun notification(state: ScanState): Notification {
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_scan)
            .setContentTitle("Buscando duplicados")
            .setContentText(state.step)
            .setProgress(state.total, state.done, state.total == 0)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            builder.setContentIntent(PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE))
        }
        val cancel = PendingIntent.getService(
            this, 1, Intent(this, ScanService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE,
        )
        builder.addAction(Notification.Action.Builder(null, "Cancelar", cancel).build())
        return builder.build()
    }
}
