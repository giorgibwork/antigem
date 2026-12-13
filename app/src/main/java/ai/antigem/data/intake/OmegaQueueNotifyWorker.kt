package ai.antigem.data.intake

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ai.antigem.MainActivity
import ai.antigem.R
import java.io.File
import java.util.concurrent.TimeUnit

private const val WORK_NAME = "omega_queue_notify"
private const val CHANNEL_ID = "omega_queue"
private const val NOTIFICATION_ID = 7310

/** F3 — tells the shade what is waiting in the mission queue. Reads the kernel queue read-only. */
class OmegaQueueNotifyWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val home = OmegaIntake.homePath(applicationContext)
        val queue = File("$home/.antigem/omega/queue/missions.json")
        val text = if (queue.canRead()) queue.readText() else ""
        val pending = Regex("\"status\": \"queued\"").findAll(text).count()
        val taps = Regex("\"tier\": 1").findAll(text).count() + Regex("\"tier\": 2").findAll(text).count()
        if (pending == 0) return Result.success()
        ensureChannel()
        val open = PendingIntent.getActivity(
            applicationContext, 1, Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (pending == 1) "1 mission queued" else "$pending missions queued"
        val body = when {
            taps == 1 -> "1 needs your tap"
            taps > 1 -> "$taps need your tap"
            else -> "All autonomous"
        }
        val n = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, n) } catch (_: SecurityException) {}
        return Result.success()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val m = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (m.getNotificationChannel(CHANNEL_ID) == null) {
                m.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Mission Queue", NotificationManager.IMPORTANCE_DEFAULT))
            }
        }
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<OmegaQueueNotifyWorker>(30, TimeUnit.MINUTES).build()
            )
        }
    }
}
