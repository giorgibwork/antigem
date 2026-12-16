package ai.antigem.data.singularity

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ai.antigem.MainActivity
import ai.antigem.R
import ai.antigem.data.intake.OmegaBridge
import ai.antigem.data.intake.OmegaIntake
import ai.antigem.data.intake.OmegaQueueNotifyWorker
import java.io.File
import java.util.concurrent.TimeUnit

private const val WORK_NAME = "omega_singularity_sleep"
private const val CHANNEL_ID = "omega_singularity"
private const val NOTIFICATION_ID = 7315

/**
 * Wave 3 sleep mode: every 6 hours, on charge and unmetered network only,
 * runs self_evolve.py sleep-run so upgrades are researched and verified
 * overnight. When staged upgrades or proof-ready deals are waiting in the
 * morning, one summary notification opens the Mission Queue.
 */
class OmegaSleepWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        OmegaSingularityPrefs.init(applicationContext)
        if (!OmegaSingularityPrefs.settings.value.sleepModeEnabled) return Result.success()

        // Battery guard: pause under 20% (unknown level never pauses).
        val battery = applicationContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val capacity = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (OmegaSingularityContract.isBatteryTooLow(capacity)) return Result.success()

        val paths = OmegaBridge.resolve(File(OmegaIntake.homePath(applicationContext)))
        val run = OmegaIntake.runKernelCommandSuspend(
            applicationContext, "omega-singularity-sleep",
            OmegaSingularityContract.buildSleepRunCommand(paths)
        )
        if (!run.ok) return Result.success()

        val candidatesText = runCatching {
            val file = OmegaSingularityContract.evolutionCandidatesFile(paths)
            if (file.canRead()) file.readText() else ""
        }.getOrDefault("")
        val staged = OmegaSingularityContract.parseEvolutionCandidates(candidatesText)
            .count { it.status == "STAGED_FOR_APPROVAL" }

        val dealsText = runCatching {
            val file = OmegaSingularityContract.dealsFile(paths)
            if (file.canRead()) file.readText() else ""
        }.getOrDefault("")
        val proofReady = OmegaSingularityContract.parseDeals(dealsText)
            .count { it.status == "proof_ready" }

        if (staged + proofReady > 0) postMorningSummary(staged, proofReady)
        return Result.success()
    }

    private fun postMorningSummary(staged: Int, proofReady: Int) {
        ensureChannel()
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            action = OmegaQueueNotifyWorker.ACTION_OPEN_MISSIONS
            putExtra("omega_open_missions", true)
        }
        val open = PendingIntent.getActivity(
            applicationContext, 7316, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val parts = mutableListOf<String>()
        if (staged > 0) parts += if (staged == 1) "1 upgrade staged for approval" else "$staged upgrades staged for approval"
        if (proofReady > 0) parts += if (proofReady == 1) "1 deal proof ready" else "$proofReady deal proofs ready"
        val body = parts.joinToString("; ")
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Singularity morning summary")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Singularity OS", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
        }
    }

    companion object {
        const val ACTION_OPEN_MISSIONS = "ai.antigem.action.OMEGA_SINGULARITY_OPEN"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<OmegaSleepWorker>(6, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresCharging(true)
                        .setRequiredNetworkType(NetworkType.UNMETERED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request
            )
        }
    }
}
