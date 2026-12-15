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
        val paths = OmegaBridge.resolve(File(OmegaIntake.homePath(applicationContext)))
        val text = if (paths.queueFile.canRead()) {
            runCatching { paths.queueFile.readText() }.getOrDefault("")
        } else {
            ""
        }
        val digest = OmegaMissionParser.parseDigest(text)
        if (digest.queuedTotal == 0) {
            try { NotificationManagerCompat.from(applicationContext).cancel(NOTIFICATION_ID) } catch (_: SecurityException) {}
            return Result.success()
        }
        ensureChannel()
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            action = ACTION_OPEN_MISSIONS
            putExtra("omega_open_missions", true)
        }
        val open = PendingIntent.getActivity(
            applicationContext, 1, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (digest.queuedTotal == 1) "1 mission queued" else "${digest.queuedTotal} missions queued"
        val bodyParts = mutableListOf<String>()
        if (digest.tier1Queued.isNotEmpty()) {
            bodyParts.add(
                if (digest.tier1Queued.size == 1) "1 needs your tap"
                else "${digest.tier1Queued.size} need your tap"
            )
        }
        if (digest.tier2Queued.isNotEmpty()) {
            bodyParts.add(
                if (digest.tier2Queued.size == 1) "1 Tier-2 queued"
                else "${digest.tier2Queued.size} Tier-2 queued"
            )
        }
        if (digest.tier0Count > 0) {
            bodyParts.add(
                if (digest.tier0Count == 1) "1 autonomous"
                else "${digest.tier0Count} autonomous"
            )
        }
        val body = if (bodyParts.isEmpty()) "All autonomous" else bodyParts.joinToString("; ")
        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .setAutoCancel(true)
        if (digest.tier1Queued.isNotEmpty()) {
            val card = digest.tier1Queued.first()
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(card.goal.take(140)))
            val approveIntent = Intent(applicationContext, OmegaQueueActionReceiver::class.java).apply {
                action = OmegaQueueActionReceiver.ACTION_APPROVE
                putExtra(OmegaQueueActionReceiver.EXTRA_MISSION_ID, card.id)
                putExtra(OmegaQueueActionReceiver.EXTRA_NOTIFICATION_ID, NOTIFICATION_ID)
            }
            val approvePi = PendingIntent.getBroadcast(
                applicationContext, 7311, approveIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val rejectIntent = Intent(applicationContext, OmegaQueueActionReceiver::class.java).apply {
                action = OmegaQueueActionReceiver.ACTION_REJECT
                putExtra(OmegaQueueActionReceiver.EXTRA_MISSION_ID, card.id)
                putExtra(OmegaQueueActionReceiver.EXTRA_NOTIFICATION_ID, NOTIFICATION_ID)
            }
            val rejectPi = PendingIntent.getBroadcast(
                applicationContext, 7312, rejectIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_menu_send, "Approve", approvePi)
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Reject", rejectPi)
        }
        val n = builder.build()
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
        const val ACTION_OPEN_MISSIONS = "ai.antigem.action.OMEGA_NOTIFY_OPEN"

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<OmegaQueueNotifyWorker>(30, TimeUnit.MINUTES).build()
            )
        }
    }
}
