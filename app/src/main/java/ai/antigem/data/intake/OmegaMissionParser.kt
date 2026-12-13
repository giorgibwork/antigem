package ai.antigem.data.intake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class QueuedMission(
    val id: String,
    val goal: String,
    val tier: Int,
    val status: String,
    val domain: String
)

data class QueueDigest(
    val queuedTotal: Int,
    val tier0Count: Int,
    val tier1Queued: List<QueuedMission>,
    val tier2Queued: List<QueuedMission>
)

object OmegaMissionParser {
    private val emptyDigest = QueueDigest(
        queuedTotal = 0,
        tier0Count = 0,
        tier1Queued = emptyList(),
        tier2Queued = emptyList()
    )

    fun parseDigest(jsonText: String): QueueDigest {
        if (jsonText.isBlank()) return emptyDigest
        return try {
            val root = Json.parseToJsonElement(jsonText).jsonArray
            var tier0Count = 0
            val tier1Queued = mutableListOf<QueuedMission>()
            val tier2Queued = mutableListOf<QueuedMission>()
            for (element in root) {
                val obj = runCatching { element.jsonObject }.getOrNull() ?: continue
                val status = obj["status"]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() } ?: continue
                if (status != "queued") continue
                val id = obj["id"]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() } ?: ""
                val goal = obj["goal"]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() } ?: ""
                val tier = obj["tier"]?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() } ?: 0
                val domain = obj["domain"]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() } ?: "general"
                val mission = QueuedMission(id = id, goal = goal, tier = tier, status = status, domain = domain)
                when {
                    tier <= 0 -> tier0Count++
                    tier == 1 -> tier1Queued.add(mission)
                    else -> tier2Queued.add(mission)
                }
            }
            QueueDigest(
                queuedTotal = tier0Count + tier1Queued.size + tier2Queued.size,
                tier0Count = tier0Count,
                tier1Queued = tier1Queued,
                tier2Queued = tier2Queued
            )
        } catch (e: Exception) {
            emptyDigest
        }
    }

    fun isOneTapActionAllowed(jsonText: String, missionId: String): Boolean {
        if (missionId.isBlank()) return false
        return parseDigest(jsonText).tier1Queued.any { it.id == missionId }
    }
}
