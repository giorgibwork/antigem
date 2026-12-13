package ai.antigem.data.intake

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.util.concurrent.TimeUnit

private const val WORK_NAME = "omega_file_watcher"
private const val PREFS = "omega_watcher_state"
private const val KEY_SEEN = "seen"

/** F6 — dropped files become memory (kernel ingest) so future missions find them in context. */
class OmegaWatcherWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val home = OmegaIntake.homePath(applicationContext)
        val dir = File("$home/Inbox/incoming")
        if (!dir.isDirectory) return Result.success()
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = (prefs.getStringSet(KEY_SEEN, emptySet()) ?: emptySet()).toMutableSet()
        val fresh = dir.listFiles()?.filter { it.isFile && !seen.contains(it.name) } ?: emptyList()
        if (fresh.isEmpty()) return Result.success()
        fresh.forEach {
            OmegaIntake.runKernelCommand(applicationContext, "omega-ingest",
                "cd $home/projects/Absolute-max && TMPDIR=\$HOME python3 exocortex/memory_door.py ingest " +
                    OmegaIntake.shellQuote(it.absolutePath) + " --source watcher")
            seen.add(it.name)
        }
        prefs.edit().putStringSet(KEY_SEEN, seen.toList().takeLast(500).toSet()).apply()
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<OmegaWatcherWorker>(15, TimeUnit.MINUTES).build()
            )
        }
    }
}
