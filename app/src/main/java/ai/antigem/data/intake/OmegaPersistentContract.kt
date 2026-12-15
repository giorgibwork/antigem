package ai.antigem.data.intake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.util.Locale

data class PersistentState(
    val active: Boolean = false,
    val mode: String = "IDLE",
    val missionId: String = "",
    val goal: String = "",
    val tier: Int = 0,
    val budgetMinutes: Int = 240,
    val startedTs: Double = 0.0,
    val deadlineTs: Double = 0.0,
    val passNum: Int = 0,
    val maxPasses: Int = 6,
    val phase: String = "IDLE",
    val sleepSeconds: Int = 0,
    val lastError: String = "",
    val claimIds: List<String> = emptyList(),
    val updatedTs: Double = 0.0,
    val activeNodeId: String = "",
    val treeBranches: Int = 1,
    val treeNodes: Int = 0,
    val lastSupervisorAction: String = "",
    val lastDiagnosis: String = "",
    val pendingSteers: Int = 0,
    val pendingFollowups: Int = 0,
    val worktreePath: String = ""
)

/**
 * Pure-JVM contract for Phase 2 OMEGA Persistent Mode: the state file written by
 * persistent_runner.py, the deadline presets and the CLI commands the app shells out to.
 * No android.* imports, so every function here is unit-testable on the JVM.
 */
object OmegaPersistentContract {
    val DURATION_PRESETS_MIN: List<Int> = listOf(60, 240, 720, 1440)

    const val ACTION_START = "ai.antigem.persistent.ACTION_START"
    const val ACTION_PAUSE = "ai.antigem.persistent.ACTION_PAUSE"
    const val ACTION_RESUME = "ai.antigem.persistent.ACTION_RESUME"
    const val ACTION_STOP = "ai.antigem.persistent.ACTION_STOP"

    fun stateFile(paths: OmegaBridgePaths): File = File(paths.queueFile.parentFile, "persistent_state.json")

    fun inboxFile(paths: OmegaBridgePaths): File = File(paths.queueFile.parentFile, "persistent_inbox.jsonl")

    fun treeFile(paths: OmegaBridgePaths): File = File(paths.queueFile.parentFile, "persistent_tree.jsonl")

    fun parseState(jsonText: String): PersistentState {
        if (jsonText.isBlank()) return PersistentState()
        val root = try {
            Json.parseToJsonElement(jsonText)
        } catch (e: Exception) {
            return PersistentState()
        }
        val obj = root as? JsonObject ?: return PersistentState()
        val claimIds = claimIdsOf(obj)
        return PersistentState(
            active = obj.booleanField("active") ?: false,
            mode = obj.stringField("mode") ?: obj.stringField("status") ?: "IDLE",
            missionId = obj.stringField("mission_id") ?: obj.stringField("missionId") ?: obj.stringField("id") ?: "",
            goal = obj.stringField("goal") ?: "",
            tier = obj.intField("tier") ?: 0,
            budgetMinutes = obj.intField("budget_minutes") ?: obj.intField("budgetMinutes") ?: 240,
            startedTs = obj.doubleField("started_ts") ?: obj.doubleField("startedTs") ?: 0.0,
            deadlineTs = obj.doubleField("deadline_ts") ?: obj.doubleField("deadlineTs") ?: 0.0,
            passNum = obj.intField("pass_num") ?: obj.intField("passNum") ?: obj.intField("pass_number") ?: 0,
            maxPasses = obj.intField("max_passes") ?: obj.intField("maxPasses") ?: 6,
            phase = obj.stringField("phase") ?: obj.stringField("mode") ?: "IDLE",
            sleepSeconds = obj.intField("sleep_seconds") ?: obj.intField("sleepSeconds") ?: 0,
            lastError = obj.stringField("last_error") ?: obj.stringField("lastError") ?: obj.stringField("error") ?: "",
            claimIds = claimIds,
            updatedTs = obj.doubleField("updated_ts") ?: obj.doubleField("updatedTs") ?: 0.0,
            activeNodeId = obj.stringField("active_node_id") ?: obj.stringField("activeNodeId") ?: "",
            treeBranches = obj.intField("tree_branches") ?: obj.intField("treeBranches") ?: 1,
            treeNodes = obj.intField("tree_nodes") ?: obj.intField("treeNodes") ?: 0,
            lastSupervisorAction = obj.stringField("last_supervisor_action") ?: obj.stringField("lastSupervisorAction") ?: "",
            lastDiagnosis = obj.stringField("last_diagnosis") ?: obj.stringField("lastDiagnosis") ?: "",
            pendingSteers = obj.intField("pending_steers") ?: obj.intField("pendingSteers") ?: 0,
            pendingFollowups = obj.intField("pending_followups") ?: obj.intField("pendingFollowups") ?: 0,
            worktreePath = obj.stringField("worktree_path") ?: obj.stringField("worktreePath") ?: ""
        )
    }

    fun isRunning(state: PersistentState): Boolean =
        state.active && state.mode in setOf("ACTIVE", "SLEEPING", "PAUSED")

    fun shouldHoldWakeLock(state: PersistentState): Boolean =
        state.active && state.mode == "ACTIVE"

    fun formatDurationShort(minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        if (safe < 60) return "${safe}m"
        val hours = safe / 60
        val mins = safe % 60
        return if (mins == 0) "${hours}h" else "${hours}h ${mins}m"
    }

    fun formatElapsedVsBudget(state: PersistentState, nowEpochSec: Double): String {
        val elapsedMinutes = if (state.startedTs <= 0.0) {
            0
        } else {
            ((nowEpochSec - state.startedTs) / 60.0).toInt().coerceAtLeast(0)
        }
        val budget = state.budgetMinutes.coerceAtLeast(0)
        fun hhmm(totalMinutes: Int): String =
            String.format(Locale.US, "%02d:%02d", totalMinutes / 60, totalMinutes % 60)
        return "${hhmm(elapsedMinutes)} / ${hhmm(budget)}"
    }

    /** Codex status line: "Working (4m 39s • pause to interrupt)" — one plain line above the composer. */
    fun statusLine(state: PersistentState, nowEpochSec: Double, binding: String = "pause"): String {
        val header = when (state.mode) {
            "ACTIVE" -> "Working"
            "SLEEPING" -> "Sleeping"
            "PAUSED" -> "Paused"
            "ESCALATED" -> "Escalated"
            else -> "Goal"
        }
        return "$header (${formatElapsedCompact(state, nowEpochSec)} • $binding to interrupt)"
    }

    /** Codex-style compact elapsed: "45s", "4m 39s", "2h 03m 09s" (0 when not started / clock before start). */
    fun formatElapsedCompact(state: PersistentState, nowEpochSec: Double): String {
        val secs = if (state.startedTs <= 0.0) 0L else (nowEpochSec - state.startedTs).toLong().coerceAtLeast(0L)
        val h = secs / 3600
        val m = (secs % 3600) / 60
        val sec = secs % 60
        return when {
            h > 0 -> String.format(Locale.US, "%dh %02dm %02ds", h, m, sec)
            m > 0 -> String.format(Locale.US, "%dm %02ds", m, sec)
            else -> "${sec}s"
        }
    }

    fun chipLabel(state: PersistentState, armedMinutes: Int?): String {
        if (state.active && state.mode == "ACTIVE") {
            return "∞ ACTIVE · P${state.passNum.coerceAtLeast(1)}"
        }
        if (state.active && state.mode == "SLEEPING") {
            return "∞ SLEEPING · P${state.passNum.coerceAtLeast(1)}"
        }
        if (state.active && state.mode == "PAUSED") {
            return "∞ PAUSED"
        }
        if (armedMinutes != null) {
            return "∞ ${formatDurationShort(armedMinutes)}"
        }
        return "∞"
    }

    fun supervisorBadgeText(state: PersistentState): String =
        if (state.lastSupervisorAction.isNotBlank()) "SUPERVISOR · ${state.lastSupervisorAction}" else ""

    fun treeSummaryText(state: PersistentState): String =
        if (state.treeNodes > 0) {
            "${state.treeNodes} nodes · ${state.treeBranches.coerceAtLeast(1)} branch${if (state.treeBranches > 1) "es" else ""}"
        } else {
            ""
        }

    fun envPrefixWithState(paths: OmegaBridgePaths): String =
        "${OmegaBridge.envPrefix(paths)} OMEGA_PERSISTENT_STATE=${OmegaIntake.shellQuote(stateFile(paths).absolutePath)}" +
            " OMEGA_PERSISTENT_TREE=${OmegaIntake.shellQuote(treeFile(paths).absolutePath)}" +
            " OMEGA_PERSISTENT_INBOX=${OmegaIntake.shellQuote(inboxFile(paths).absolutePath)}"

    fun buildStartCommand(
        paths: OmegaBridgePaths,
        goal: String,
        budgetMinutes: Int,
        maxPasses: Int = 6
    ): String {
        val runner = OmegaIntake.shellQuote(File(paths.exocortexDir, "persistent_runner.py").absolutePath)
        return "${envPrefixWithState(paths)} python3 $runner start --goal ${OmegaIntake.shellQuote(goal)} " +
            "--budget-minutes ${budgetMinutes.coerceIn(15, 1440)} --max-passes ${maxPasses.coerceIn(1, 24)} --detach"
    }

    fun buildPauseCommand(paths: OmegaBridgePaths): String =
        persistentCommand(paths, "pause")

    fun buildResumeCommand(paths: OmegaBridgePaths): String =
        persistentCommand(paths, "resume")

    fun buildStopCommand(paths: OmegaBridgePaths): String =
        persistentCommand(paths, "stop")

    fun buildSteerCommand(paths: OmegaBridgePaths, message: String): String {
        val runner = OmegaIntake.shellQuote(File(paths.exocortexDir, "persistent_runner.py").absolutePath)
        return "${envPrefixWithState(paths)} python3 $runner steer --message ${OmegaIntake.shellQuote(message)}"
    }

    fun buildFollowUpCommand(paths: OmegaBridgePaths, goal: String, budgetMinutes: Int? = null): String {
        val runner = OmegaIntake.shellQuote(File(paths.exocortexDir, "persistent_runner.py").absolutePath)
        val base = "${envPrefixWithState(paths)} python3 $runner followup --goal ${OmegaIntake.shellQuote(goal)}"
        if (budgetMinutes != null) {
            return "$base --budget-minutes ${budgetMinutes.coerceIn(15, 1440)}"
        }
        return base
    }

    private fun persistentCommand(paths: OmegaBridgePaths, verb: String): String {
        val runner = OmegaIntake.shellQuote(File(paths.exocortexDir, "persistent_runner.py").absolutePath)
        return "${envPrefixWithState(paths)} python3 $runner $verb"
    }

    private fun JsonObject.stringField(name: String): String? {
        val prim = this[name] as? JsonPrimitive ?: return null
        return if (prim.isString) prim.content else null
    }

    private fun JsonObject.intField(name: String): Int? {
        val prim = this[name] as? JsonPrimitive ?: return null
        if (prim.isString) return null
        return prim.intOrNull ?: prim.doubleOrNull?.toInt()
    }

    private fun JsonObject.doubleField(name: String): Double? {
        val prim = this[name] as? JsonPrimitive ?: return null
        if (prim.isString) return null
        return prim.doubleOrNull
    }

    private fun JsonObject.booleanField(name: String): Boolean? {
        val prim = this[name] as? JsonPrimitive ?: return null
        if (prim.isString) return null
        return prim.booleanOrNull
    }

    private fun claimIdsOf(obj: JsonObject): List<String> {
        val element: JsonElement? = obj["claim_ids"] ?: obj["claimIds"] ?: obj["claims"]
        val array = element as? JsonArray ?: return emptyList()
        val out = mutableListOf<String>()
        for (item in array) {
            val prim = item as? JsonPrimitive ?: continue
            if (prim.isString) {
                out.add(prim.content)
            }
        }
        return out
    }
}
