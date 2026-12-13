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

object OmegaWatcherLogic {
    data class WatchRunResult(
        val succeeded: Set<String>,
        val failed: Set<String>,
        val updatedSeen: Set<String>
    )

    suspend fun processUnseen(
        incomingDir: File,
        alreadySeen: Set<String>,
        ingest: suspend (File) -> Boolean
    ): WatchRunResult {
        if (!incomingDir.isDirectory) {
            return WatchRunResult(emptySet(), emptySet(), alreadySeen)
        }
        val fresh = incomingDir.listFiles()
            ?.filter { it.isFile && !it.name.startsWith(".") && it.name !in alreadySeen }
            ?.sortedBy { it.name }
            .orEmpty()
        val succeeded = mutableSetOf<String>()
        val failed = mutableSetOf<String>()
        val updatedSeen = alreadySeen.toMutableSet()
        for (file in fresh) {
            if (ingest(file)) {
                succeeded.add(file.name)
                updatedSeen.add(file.name)
            } else {
                failed.add(file.name)
            }
        }
        val capped: Set<String> = if (updatedSeen.size <= 500) {
            updatedSeen.toSet()
        } else {
            val kept = linkedSetOf<String>()
            kept.addAll(succeeded)
            for (name in updatedSeen.toList().asReversed()) {
                if (kept.size >= 500) break
                kept.add(name)
            }
            kept.toSet()
        }
        return WatchRunResult(succeeded.toSet(), failed.toSet(), capped)
    }
}

/** F6 — dropped files become memory (kernel ingest) so future missions find them in context. */
class OmegaWatcherWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val paths = OmegaBridge.resolve(File(OmegaIntake.homePath(applicationContext)))
        if (!paths.incomingDir.exists() && paths.incomingDir.parentFile?.isDirectory == true) {
            paths.incomingDir.mkdirs()
        }
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = (prefs.getStringSet(KEY_SEEN, emptySet()) ?: emptySet()).toSet()
        val res = OmegaWatcherLogic.processUnseen(paths.incomingDir, seen) { file ->
            OmegaIntake.runKernelCommandSuspend(
                applicationContext, "omega-ingest",
                OmegaBridge.buildIngestCommand(paths, file.absolutePath, "watcher")
            ).ok
        }
        if (res.succeeded.isNotEmpty()) {
            prefs.edit().putStringSet(KEY_SEEN, res.updatedSeen).apply()
        }
        return if (res.failed.isNotEmpty()) Result.retry() else Result.success()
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
