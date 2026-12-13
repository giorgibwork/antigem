package ai.antigem.data.intake

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

private const val WORK_NAME = "omega_nightly_backup"

/** F5 — nightly kernel backup through the kernel's own backup tool. */
class OmegaBackupWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        OmegaIntake.runKernelCommand(applicationContext, "omega-backup",
            "sh ${OmegaIntake.homePath(applicationContext)}/tools/omega_backup.py >/dev/null 2>&1 || python3 ${OmegaIntake.homePath(applicationContext)}/tools/omega_backup.py")
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<OmegaBackupWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
