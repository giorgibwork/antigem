package ai.antigem.data.intake

import android.content.Context

/** One place that turns the Omega background machinery on. */
object OmegaWorkers {
    fun schedule(context: Context) {
        OmegaQueueNotifyWorker.schedule(context)
        OmegaBackupWorker.schedule(context)
        OmegaWatcherWorker.schedule(context)
        ai.antigem.data.singularity.OmegaSleepWorker.schedule(context)
    }
}
