package ai.antigem.data.intake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import java.net.URLEncoder

data class EgoTab(
    val id: String,
    val title: String,
    val url: String,
    val webSocketUrl: String,
    val type: String,
)

data class ViewportPoint(val x: Int, val y: Int)

/**
 * Pure-JVM helpers for talking Chrome DevTools Protocol (CDP) to the real
 * Termux Chromium 159 on 127.0.0.1:19333. No Android framework imports, so
 * every function here is 100% unit-testable on the JVM.
 */
object EgoCdpProtocol {
    const val DEFAULT_PORT = 19333
    const val DEFAULT_VIEWPORT_WIDTH = 412
    const val DEFAULT_VIEWPORT_HEIGHT = 780
    const val MOBILE_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 15; POCO F6 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Mobile Safari/537.36"

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "about:blank"
        if (trimmed.contains("://") || trimmed.startsWith("about:")) return trimmed
        val looksLikeDomain = trimmed.contains('.') && trimmed.none { it.isWhitespace() }
        return if (looksLikeDomain) {
            "https://$trimmed"
        } else {
            "https://duckduckgo.com/?q=" + URLEncoder.encode(trimmed, "UTF-8")
        }
    }

    fun parseTargetsJson(jsonText: String): List<EgoTab> {
        if (jsonText.isBlank()) return emptyList()
        val root = try {
            Json.parseToJsonElement(jsonText)
        } catch (_: Exception) {
            return emptyList()
        }
        val array = root as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val type = obj.stringField("type") ?: return@mapNotNull null
            if (type != "page") return@mapNotNull null
            val id = obj.stringField("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val wsUrl = obj.stringField("webSocketDebuggerUrl")?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            EgoTab(
                id = id,
                title = obj.stringField("title") ?: "",
                url = obj.stringField("url") ?: "",
                webSocketUrl = wsUrl,
                type = type,
            )
        }
    }

    fun parseSpacesJson(jsonText: String): Map<String, String> {
        if (jsonText.isBlank()) return emptyMap()
        val root = try {
            Json.parseToJsonElement(jsonText)
        } catch (_: Exception) {
            return emptyMap()
        }
        val obj = root as? JsonObject ?: return emptyMap()
        val inverted = LinkedHashMap<String, String>()
        for ((spaceName, element) in obj) {
            val prim = element as? JsonPrimitive
            val targetId = if (prim != null && prim.isString) prim.content.takeIf { it.isNotBlank() } else null
            if (spaceName.isNotBlank() && targetId != null) {
                inverted[targetId] = spaceName
            }
        }
        return inverted
    }

    fun parseVersionBrowser(jsonText: String): String? {
        if (jsonText.isBlank()) return null
        val root = try {
            Json.parseToJsonElement(jsonText)
        } catch (_: Exception) {
            return null
        }
        val obj = root as? JsonObject ?: return null
        return obj.stringField("Browser")?.takeIf { it.isNotBlank() }
    }

    fun mapTouchToViewport(
        touchX: Float,
        touchY: Float,
        canvasWidth: Float,
        canvasHeight: Float,
        viewportWidth: Int,
        viewportHeight: Int,
    ): ViewportPoint {
        if (canvasWidth <= 0f || canvasHeight <= 0f || viewportWidth <= 0 || viewportHeight <= 0) {
            return ViewportPoint(0, 0)
        }
        val x = (touchX / canvasWidth * viewportWidth).toInt().coerceIn(0, viewportWidth - 1)
        val y = (touchY / canvasHeight * viewportHeight).toInt().coerceIn(0, viewportHeight - 1)
        return ViewportPoint(x, y)
    }

    fun buildCdpCommand(id: Int, method: String, params: Map<String, JsonElement> = emptyMap()): String {
        val root = buildJsonObject {
            put("id", JsonPrimitive(id))
            put("method", JsonPrimitive(method))
            put("params", buildJsonObject {
                params.forEach { (key, value) -> put(key, value) }
            })
        }
        return root.toString()
    }

    fun buildStartScreencastCommand(
        id: Int,
        maxWidth: Int = DEFAULT_VIEWPORT_WIDTH,
        maxHeight: Int = DEFAULT_VIEWPORT_HEIGHT,
        quality: Int = 72,
    ): String = buildCdpCommand(
        id,
        "Page.startScreencast",
        mapOf(
            "format" to JsonPrimitive("jpeg"),
            "quality" to JsonPrimitive(quality),
            "maxWidth" to JsonPrimitive(maxWidth),
            "maxHeight" to JsonPrimitive(maxHeight),
            "everyNthFrame" to JsonPrimitive(1),
        ),
    )

    fun buildScreencastAckCommand(id: Int, sessionId: Int): String = buildCdpCommand(
        id,
        "Page.screencastFrameAck",
        mapOf("sessionId" to JsonPrimitive(sessionId)),
    )

    fun buildEmulationCommand(
        id: Int,
        width: Int = DEFAULT_VIEWPORT_WIDTH,
        height: Int = DEFAULT_VIEWPORT_HEIGHT,
    ): String = buildCdpCommand(
        id,
        "Emulation.setDeviceMetricsOverride",
        mapOf(
            "width" to JsonPrimitive(width),
            "height" to JsonPrimitive(height),
            "deviceScaleFactor" to JsonPrimitive(2),
            "mobile" to JsonPrimitive(true),
        ),
    )

    fun buildMouseEventCommand(
        id: Int,
        type: String,
        x: Int,
        y: Int,
        button: String = "left",
        clickCount: Int = 1,
        deltaY: Double? = null,
    ): String = buildCdpCommand(
        id,
        "Input.dispatchMouseEvent",
        buildMap<String, JsonElement> {
            put("type", JsonPrimitive(type))
            put("x", JsonPrimitive(x))
            put("y", JsonPrimitive(y))
            put("button", JsonPrimitive(button))
            put("clickCount", JsonPrimitive(clickCount))
            if (deltaY != null) {
                put("deltaX", JsonPrimitive(0.0))
                put("deltaY", JsonPrimitive(deltaY))
            }
        },
    )

    fun buildInsertTextCommand(id: Int, text: String): String = buildCdpCommand(
        id,
        "Input.insertText",
        mapOf("text" to JsonPrimitive(text)),
    )

    fun buildKeyEventCommand(
        id: Int,
        type: String,
        key: String,
        code: String = key,
        windowsVirtualKeyCode: Int = 0,
    ): String = buildCdpCommand(
        id,
        "Input.dispatchKeyEvent",
        mapOf(
            "type" to JsonPrimitive(type),
            "key" to JsonPrimitive(key),
            "code" to JsonPrimitive(code),
            "windowsVirtualKeyCode" to JsonPrimitive(windowsVirtualKeyCode),
        ),
    )

    /**
     * Shell command that launches Termux Chromium headless in the background,
     * detached, with a persistent profile directory (so logins survive), then
     * waits up to about 10 seconds for the CDP HTTP endpoint to answer.
     */
    fun buildChromiumLaunchCommand(homePath: String, port: Int = DEFAULT_PORT): String {
        val profileDir = if (homePath.isBlank()) {
            "~/.agent-browser-profile"
        } else {
            homePath.trimEnd('/') + "/.agent-browser-profile"
        }
        val args = "--headless=new --no-sandbox --disable-gpu --disable-dev-shm-usage --mute-audio " +
            "--disable-blink-features=AutomationControlled " +
            "--remote-allow-origins=* " +
            "--user-agent=" + shellQuote(MOBILE_USER_AGENT) + " " +
            "--remote-debugging-port=" + port + " " +
            "--user-data-dir=" + shellQuote(profileDir) + " " +
            "--window-size=" + DEFAULT_VIEWPORT_WIDTH + "," + DEFAULT_VIEWPORT_HEIGHT
        val probes = (1..50).joinToString(" ")
        return "if ! command -v chromium-browser >/dev/null 2>&1 && ! command -v chromium >/dev/null 2>&1; then export DEBIAN_FRONTEND=noninteractive; echo 'deb https://packages-cf.termux.dev/apt/termux-main stable main' > \"\$PREFIX/etc/apt/sources.list\"; apt-get update -o Acquire::AllowInsecureRepositories=true && apt-get install -y --allow-unauthenticated -o Dpkg::Options::=--force-confold termux-keyring && apt-get update && apt-get install -y -o Dpkg::Options::=--force-confold x11-repo && apt-get update && apt-get install -y -o Dpkg::Options::=--force-confold chromium nodejs-lts curl; fi; " +
            "(command -v chromium-browser >/dev/null 2>&1 && nohup setsid chromium-browser " + args +
            " about:blank </dev/null >/dev/null 2>&1 & || nohup setsid chromium " + args +
            " about:blank </dev/null >/dev/null 2>&1 &)\n" +
            "for i in " + probes + "; do curl -fs http://127.0.0.1:" + port +
            "/json/version >/dev/null 2>&1 && break; sleep 0.2; done; " +
            "curl -s http://127.0.0.1:" + port + "/json/version"
    }

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    private fun JsonObject.stringField(name: String): String? =
        (this[name] as? JsonPrimitive)?.contentOrNull
}
