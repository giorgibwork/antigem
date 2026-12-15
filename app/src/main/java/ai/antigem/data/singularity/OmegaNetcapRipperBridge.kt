package ai.antigem.data.singularity

import android.content.Context
import ai.antigem.data.intake.KernelRunResult
import ai.antigem.data.intake.OmegaBridge
import ai.antigem.data.intake.OmegaIntake
import ai.antigem.data.netcap.NetFlow
import ai.antigem.data.netcap.NetStore
import ai.antigem.data.netcap.NetcapApi
import ai.antigem.data.netcap.NetRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Wave 2 bridge to netcap_ripper.py: takes the HTTP 2xx flows the Network
 * Interceptor already captured, enriches the first 15 with their full flow
 * detail + request/response bodies through the engine's real routes
 * (`GET /v1/ui/flow?id=...`, `GET /v1/ui/body?id=...&side=...&view=file`),
 * redacts secret request headers BEFORE anything is written to disk, and
 * hands the clean export JSON to the ripper to generate a scraper + Apify
 * actor blueprint.
 */
object OmegaNetcapRipperBridge {
    private const val DETAIL_LIMIT = 15
    private const val MAX_REQUEST_BODY_BYTES = 65_536L
    private const val MAX_RESPONSE_BODY_BYTES = 262_144L
    private const val BODY_TEXT_LIMIT = 32_768

    suspend fun ripCapturedFlows(context: Context, slug: String = ""): KernelRunResult =
        withContext(Dispatchers.IO) {
            val paths = OmegaBridge.resolve(File(OmegaIntake.homePath(context)))
            val flows = NetStore.rows.value.filter { it.isHttp && it.status in 200..299 }
            val exportDir = OmegaSingularityContract.netcapExportsDir(paths)
            exportDir.mkdirs()
            val exportFile = File(exportDir, "session_${System.currentTimeMillis()}.json")
            val array = JSONArray()
            flows.forEachIndexed { index, row ->
                val detail = if (index < DETAIL_LIMIT) flowDetailOrNull(row) else null
                array.put(flowExportObject(row, detail))
            }
            val effectiveSlug = slug.trim().ifBlank { slugFromFlows(flows) }
            val export = JSONObject()
                .put("slug", effectiveSlug)
                .put("exported_ts", System.currentTimeMillis() / 1000.0)
                .put("count", flows.size)
                .put("flows", array)
            exportFile.writeText(export.toString())

            if (flows.isEmpty()) {
                return@withContext KernelRunResult(
                    false,
                    "No captured HTTP 2xx flows to rip yet. Exported 0 flows to ${exportDir.absolutePath}"
                )
            }
            val result = OmegaIntake.runKernelCommandSuspend(
                context, "omega-netcap-rip",
                OmegaSingularityContract.buildNetcapRipCommand(paths, exportFile.absolutePath, effectiveSlug)
            )
            val summary = "Exported ${flows.size} flows to ${exportFile.absolutePath} (slug $effectiveSlug)"
            if (result.ok) KernelRunResult(true, "$summary · ${result.detail}")
            else KernelRunResult(false, "$summary · rip failed: ${result.detail}")
        }

    /** Full flow detail via the verified route; null when the engine cannot answer. */
    private suspend fun flowDetailOrNull(row: NetRow): NetFlow? = try {
        NetFlow.parse(NetcapApi.get("/v1/ui/flow", mapOf("id" to row.id)))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** One body side via the verified route: the engine returns a file path to read. */
    private suspend fun bodyTextOrEmpty(flowId: Long, side: String): String = try {
        val r = NetcapApi.get(
            "/v1/ui/body",
            mapOf("id" to flowId, "side" to side, "view" to "file", "pretty" to 0)
        )
        val path = r.optString("path")
        if (path.isBlank()) "" else File(path).readText().take(BODY_TEXT_LIMIT)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ""
    }

    /**
     * One export flow in the kernel ripper's schema. Request headers are
     * redacted through the pure-JVM fence before they can reach /sdcard, so
     * raw Authorization / Cookie / API-key values never hit disk. Bodies are
     * only fetched for present, textual, size-bounded payloads.
     */
    private suspend fun flowExportObject(row: NetRow, flow: NetFlow?): JSONObject {
        if (flow == null) {
            return rowMetadata(row)
                .put("content_type", row.resType)
                .put("request_headers", JSONObject())
                .put("request_body", "")
                .put("response_body", "")
        }
        val redactedHeaders = OmegaSingularityContract.redactSensitiveHeaders(flow.reqHeaders.toMap())
        val requestBody = if (flow.req.present && flow.req.text &&
            flow.req.decodedSize <= MAX_REQUEST_BODY_BYTES
        ) {
            bodyTextOrEmpty(row.id, "req")
        } else {
            ""
        }
        val responseBody = if (flow.res.present && flow.res.text &&
            flow.res.decodedSize <= MAX_RESPONSE_BODY_BYTES
        ) {
            bodyTextOrEmpty(row.id, "res")
        } else {
            ""
        }
        val contentType = flow.res.contentType.ifBlank {
            flow.resHeaders.firstOrNull { it.first.equals("Content-Type", ignoreCase = true) }?.second.orEmpty()
        }.ifBlank { flow.req.contentType }
        return JSONObject()
            .put("id", row.id)
            .put("method", flow.row.method.ifBlank { row.method })
            .put("url", flow.row.url.ifBlank { row.url })
            .put("host", flow.row.host.ifBlank { row.host })
            .put("path", flow.row.path.ifBlank { row.path })
            .put("status", if (flow.row.status != 0) flow.row.status else row.status)
            .put("content_type", contentType)
            .put("app", flow.row.app.ifBlank { row.app })
            .put("request_headers", JSONObject(redactedHeaders))
            .put("request_body", requestBody)
            .put("response_body", responseBody)
    }

    private fun rowMetadata(row: NetRow): JSONObject = JSONObject()
        .put("id", row.id)
        .put("kind", row.kind)
        .put("app", row.app)
        .put("method", row.method)
        .put("scheme", row.scheme)
        .put("host", row.host)
        .put("port", row.port)
        .put("path", row.path)
        .put("query", row.query)
        .put("url", row.url)
        .put("status", row.status)
        .put("req_type", row.reqType)
        .put("res_type", row.resType)
        .put("req_size", row.reqSize)
        .put("res_size", row.resSize)
        .put("ms", row.ms)

    private fun slugFromFlows(flows: List<NetRow>): String {
        val host = flows.firstOrNull { it.host.isNotBlank() }?.host.orEmpty()
        val slug = host.lowercase(Locale.US)
            .replace(Regex("""[^a-z0-9]+"""), "-")
            .trim('-', '.')
            .take(40)
        return slug.ifBlank { "netcap-session" }
    }
}
