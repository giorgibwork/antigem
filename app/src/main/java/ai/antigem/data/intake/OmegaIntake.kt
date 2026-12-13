package ai.antigem.data.intake

import android.content.Context
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.run.RunManager
import ai.antigem.data.run.RunStatus
import ai.antigem.data.service.AntiGemService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

data class KernelRunResult(val ok: Boolean, val detail: String)

/**
 * Omega intake — the app's single door to the kernel (exocortex). Calls it, never reimplements it.
 * Used by: share-to-mission (F1), queue notification (F3), backup (F5), file watcher (F6).
 */
object OmegaIntake {
    private val scope = MainScope()

    internal fun buildGoal(subject: String?, text: String?, name: String?): String {
        val body = text?.trim().orEmpty()
        val head = subject?.trim().orEmpty()
        return when {
            body.isNotEmpty() && head.isNotEmpty() && !body.contains(head) -> "$head\n\n$body"
            body.isNotEmpty() -> body
            head.isNotEmpty() -> head
            else -> name?.trim().orEmpty().ifEmpty { "Shared item" }
        }
    }

    internal fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    internal fun homePath(context: Context): String =
        LocalEnvironmentManager.getHomeDir(context.applicationContext).absolutePath

    suspend fun runKernelCommandSuspend(context: Context, name: String, command: String): KernelRunResult {
        val app = context.applicationContext
        val home = homePath(app)
        return try {
            AntiGemService.startForHomeScript(app)
            val run = RunManager.startHomeScript(app, name, command, home)
            val end = RunManager.runs.first { list ->
                list.none { it.id == run.id } || list.first { it.id == run.id }.status != RunStatus.RUNNING
            }
            val entry = end.firstOrNull { it.id == run.id }
            val ok = entry != null && entry.status != RunStatus.FAILED
            if (ok) KernelRunResult(true, name) else KernelRunResult(false, "$name failed (see Run page)")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            KernelRunResult(false, e.message ?: "$name failed")
        }
    }

    /** Runs one kernel command in the app environment (RunManager). Result on the main thread. */
    fun runKernelCommand(context: Context, name: String, command: String,
                         onDone: ((ok: Boolean, detail: String) -> Unit)? = null) {
        scope.launch {
            val r = runKernelCommandSuspend(context, name, command)
            onDone?.invoke(r.ok, r.detail)
        }
    }

    /** Queue a shared item as a mission (F1). */
    fun queue(context: Context, subject: String?, text: String?, name: String? = null,
              onDone: ((ok: Boolean, detail: String) -> Unit)? = null) {
        val goal = buildGoal(subject, text, name)
        if (goal.isBlank()) { onDone?.invoke(false, "nothing to queue"); return }
        val paths = OmegaBridge.resolve(File(homePath(context)))
        val command = OmegaBridge.buildDecreeCommand(paths, goal, "share")
        runKernelCommand(context, "omega-intake", command, onDone)
    }
}
