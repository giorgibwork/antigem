package ai.antigem.data.intake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class ClaimReceipt(
    val id: String,
    val ts: String,
    val claim: String,
    val command: String,
    val exitCode: Int?,
    val outputHash: String
)

data class MissionItem(
    val id: String,
    val goal: String,
    val tier: Int,
    val status: String,
    val domain: String,
    val source: String,
    val created: String,
    val deadline: String?,
    val budgetMinutes: Int,
    val attempts: Int,
    val evidenceIds: List<String>,
    val notes: List<String>,
    val daysUntilDeadline: Int? = null
)

data class MissionBoardSummary(
    val total: Int,
    val delivered: Int,
    val inProgress: Int,
    val queuedTier0: Int,
    val queuedTier1: Int,
    val queuedTier2: Int,
    val escalated: Int,
    val rejected: Int,
    val completionPct: Int,
    val missions: List<MissionItem>,
    val claimsById: Map<String, ClaimReceipt>,
    val overdueCount: Int = 0
)

enum class MissionFilter { ALL, NEEDS_TAP, ACTIVE, DELIVERED, FAILED }

/**
 * Read model for the Mission Queue screen (DESIGN.md v1.0): parses the kernel's queue file
 * (missions.json) and evidence ledger (claims.jsonl) into a prioritized board. Pure JVM,
 * defensive throughout: blank/invalid input yields an empty board, never a crash.
 */
object OmegaMissionBoard {

    private val emptySummary = MissionBoardSummary(
        total = 0,
        delivered = 0,
        inProgress = 0,
        queuedTier0 = 0,
        queuedTier1 = 0,
        queuedTier2 = 0,
        escalated = 0,
        rejected = 0,
        completionPct = 0,
        missions = emptyList(),
        claimsById = emptyMap()
    )

    private fun JsonObject.str(key: String): String? =
        this[key]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }

    private fun JsonObject.int(key: String): Int? =
        this[key]?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() }

    fun parseClaims(jsonlText: String): Map<String, ClaimReceipt> {
        if (jsonlText.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, ClaimReceipt>()
        for (raw in jsonlText.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val obj = try {
                Json.parseToJsonElement(line).jsonObject
            } catch (e: Exception) {
                continue
            }
            val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: continue
            val exitCode = obj.int("exit_code") ?: obj.int("exitCode")
            out[id] = ClaimReceipt(
                id = id,
                ts = obj.str("ts") ?: "",
                claim = obj.str("claim") ?: "",
                command = obj.str("command") ?: "",
                exitCode = exitCode,
                outputHash = obj.str("output_hash") ?: obj.str("outputHash") ?: ""
            )
        }
        return out
    }

    fun daysUntilDeadline(deadline: String?, todayIso: String = java.time.LocalDate.now().toString()): Int? {
        val deadlineText = deadline?.trim()?.take(10).orEmpty()
        val todayText = todayIso.trim().take(10)
        if (deadlineText.isBlank() || todayText.isBlank()) return null
        return runCatching {
            val dl = java.time.LocalDate.parse(deadlineText)
            val today = java.time.LocalDate.parse(todayText)
            java.time.temporal.ChronoUnit.DAYS.between(today, dl).toInt()
        }.getOrNull()
    }

    fun parseBoard(missionsJson: String, claimsJsonl: String, todayIso: String = java.time.LocalDate.now().toString()): MissionBoardSummary {
        val claims = parseClaims(claimsJsonl)
        if (missionsJson.isBlank()) return emptySummary.copy(claimsById = claims)
        return try {
            val root = Json.parseToJsonElement(missionsJson).jsonArray
            val missions = mutableListOf<MissionItem>()
            for (element in root) {
                val obj = runCatching { element.jsonObject }.getOrNull() ?: continue
                val deadlineEl = obj["deadline"]
                val deadline = if (deadlineEl == null || deadlineEl is JsonNull) {
                    null
                } else {
                    runCatching { deadlineEl.jsonPrimitive.contentOrNull }.getOrNull()?.takeIf { it.isNotBlank() }
                }
                val evidenceIds = obj["evidence"]
                    ?.let { runCatching { it.jsonArray }.getOrNull() }
                    ?.mapNotNull { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
                    ?: emptyList()
                val notes = obj["notes"]
                    ?.let { runCatching { it.jsonArray }.getOrNull() }
                    ?.mapNotNull { noteEl ->
                        runCatching { noteEl.jsonObject.str("note") }.getOrNull()
                            ?: runCatching { noteEl.jsonPrimitive.contentOrNull }.getOrNull()
                    }
                    ?: emptyList()
                missions.add(
                    MissionItem(
                        id = obj.str("id") ?: "",
                        goal = obj.str("goal") ?: "",
                        tier = obj.int("tier") ?: 0,
                        status = obj.str("status") ?: "queued",
                        domain = obj.str("domain") ?: "general",
                        source = obj.str("source") ?: "chat",
                        created = obj.str("created") ?: "",
                        deadline = deadline,
                        budgetMinutes = obj.int("budget_minutes") ?: 60,
                        attempts = obj.int("attempts") ?: 0,
                        evidenceIds = evidenceIds,
                        notes = notes,
                        daysUntilDeadline = daysUntilDeadline(deadline, todayIso)
                    )
                )
            }
            val sorted = missions.sortedWith(
                compareBy<MissionItem> { priorityRank(it) }
                    .thenBy { mission ->
                        mission.daysUntilDeadline?.takeIf { days ->
                            mission.status in setOf("queued", "in_progress", "escalated") && days < 0
                        } ?: Int.MAX_VALUE
                    }
                    .thenByDescending { it.created }
            )
            val overdueCount = missions.count { mission ->
                mission.status in setOf("queued", "in_progress", "escalated") &&
                    (mission.daysUntilDeadline != null && mission.daysUntilDeadline < 0)
            }
            val delivered = missions.count { it.status == "delivered" }
            val inProgress = missions.count { it.status == "in_progress" }
            val queuedTier0 = missions.count { it.status == "queued" && it.tier <= 0 }
            val queuedTier1 = missions.count { it.status == "queued" && it.tier == 1 }
            val queuedTier2 = missions.count { it.status == "queued" && it.tier >= 2 }
            val escalated = missions.count { it.status == "escalated" }
            val rejected = missions.count { it.status == "rejected" }
            val total = missions.size
            val activeTotal = total - rejected
            val completionPct = if (activeTotal <= 0) 0 else ((delivered * 100) / activeTotal).coerceIn(0, 100)
            MissionBoardSummary(
                total = total,
                delivered = delivered,
                inProgress = inProgress,
                queuedTier0 = queuedTier0,
                queuedTier1 = queuedTier1,
                queuedTier2 = queuedTier2,
                escalated = escalated,
                rejected = rejected,
                completionPct = completionPct,
                missions = sorted,
                claimsById = claims,
                overdueCount = overdueCount
            )
        } catch (e: Exception) {
            emptySummary.copy(claimsById = claims)
        }
    }

    private fun priorityRank(mission: MissionItem): Int {
        val days = mission.daysUntilDeadline
        if (mission.status in setOf("queued", "in_progress", "escalated") && days != null && days < 0) {
            return -1
        }
        return priorityRank(mission.status, mission.tier)
    }

    private fun priorityRank(status: String, tier: Int): Int = when {
        status == "escalated" -> 0
        status == "queued" && tier >= 2 -> 1
        status == "queued" && tier == 1 -> 2
        status == "in_progress" -> 3
        status == "queued" && tier <= 0 -> 4
        status == "delivered" -> 5
        status == "rejected" -> 6
        else -> 7
    }

    fun filterMissions(board: MissionBoardSummary, filter: MissionFilter): List<MissionItem> = when (filter) {
        MissionFilter.ALL -> board.missions
        MissionFilter.NEEDS_TAP -> board.missions.filter { (it.status == "queued" && it.tier >= 1) || it.status == "escalated" }
        MissionFilter.ACTIVE -> board.missions.filter { it.status == "queued" || it.status == "in_progress" }
        MissionFilter.DELIVERED -> board.missions.filter { it.status == "delivered" }
        MissionFilter.FAILED -> board.missions.filter { it.status == "escalated" || it.status == "rejected" }
    }
}
