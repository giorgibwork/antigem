package ai.antigem.data.intake

import android.content.Context
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.run.RunManager
import ai.antigem.data.run.RunStatus
import ai.antigem.data.service.AntiGemService
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * F1 — Share-target intake: text/links shared into AntiGem become kernel missions.
 * Calls the kernel (exocortex/decree.py) — never reimplements it.
 */
object OmegaIntake {
    private val scope = MainScope()

    /** Goal text a shared item becomes: its content, or its name when there is no text. */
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

    /** POSIX single-quote escaping (same shape the terminal UI uses). */
    internal fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    /** Queue a shared item as a mission. Result arrives on the main thread. */
    fun queue(context: Context, subject: String?, text: String?, name: String? = null,
              onDone: ((ok: Boolean, detail: String) -> Unit)? = null) {
        val app = context.applicationContext
        val goal = buildGoal(subject, text, name)
        if (goal.isBlank()) {
            onDone?.invoke(false, "nothing to queue")
            return
        }
        val home = LocalEnvironmentManager.getHomeDir(app).absolutePath
        val command = "cd $home/projects/Absolute-max && TMPDIR=\$HOME python3 exocortex/decree.py --source share " + shellQuote(goal)
        scope.launch {
            try {
                AntiGemService.startForHomeScript(app)
                val run = RunManager.startHomeScript(app, "omega-intake", command, home)
                val end = kotlinx.coroutines.flow.first(RunManager.runs) { list ->
                    list.none { it.id == run.id } || list.first { it.id == run.id }.status != RunStatus.RUNNING
                }
                val entry = end.firstOrNull { it.id == run.id }
                val ok = entry != null && entry.status != RunStatus.FAILED
                onDone?.invoke(ok, if (ok) goal else "intake run failed (see Run page)")
            } catch (e: Exception) {
                onDone?.invoke(false, e.message ?: "intake failed")
            }
        }
    }
}
