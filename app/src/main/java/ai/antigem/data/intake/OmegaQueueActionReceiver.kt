package ai.antigem.data.intake

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class OmegaQueueActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_APPROVE = "ai.antigem.intake.ACTION_APPROVE_TIER1"
        const val ACTION_REJECT = "ai.antigem.intake.ACTION_REJECT_TIER1"
        const val EXTRA_MISSION_ID = "mission_id"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val missionId = intent.getStringExtra(EXTRA_MISSION_ID)
        val action = intent.action
        if (missionId.isNullOrBlank()) return
        if (action != ACTION_APPROVE && action != ACTION_REJECT) return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val paths = OmegaBridge.resolve(File(OmegaIntake.homePath(context)))
                val text = if (paths.queueFile.canRead()) {
                    runCatching { paths.queueFile.readText() }.getOrDefault("")
                } else {
                    ""
                }
                if (!OmegaMissionParser.isOneTapActionAllowed(text, missionId)) return@launch
                val cmd = if (action == ACTION_APPROVE) {
                    OmegaBridge.buildApproveTier1Command(paths, missionId)
                } else {
                    OmegaBridge.buildRejectCommand(paths, missionId)
                }
                val res = OmegaIntake.runKernelCommandSuspend(context, "omega-queue-action", cmd)
                if (res.ok && notificationId >= 0) {
                    NotificationManagerCompat.from(context).cancel(notificationId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failed queue action must never crash the broadcast; the notification stays for retry.
            } finally {
                pending.finish()
            }
        }
    }
}
