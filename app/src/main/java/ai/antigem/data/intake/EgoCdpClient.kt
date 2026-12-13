package ai.antigem.data.intake

import android.util.Base64
import ai.antigem.data.remote.core.LocalDirectProxySelector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class EgoBrowserState(
    val connected: Boolean = false,
    val browserVersion: String? = null,
    val tabs: List<EgoTab> = emptyList(),
    val activeTab: EgoTab? = null,
    val frameJpeg: ByteArray? = null,
    val frameWidth: Int = EgoCdpProtocol.DEFAULT_VIEWPORT_WIDTH,
    val frameHeight: Int = EgoCdpProtocol.DEFAULT_VIEWPORT_HEIGHT,
    val statusMessage: String? = null,
    val spacesByTargetId: Map<String, String> = emptyMap(),
)

/**
 * OkHttp WebSocket CDP client for the real Termux Chromium 159 on
 * 127.0.0.1:19333 (never Android WebView). One WebSocket per tab drives
 * Page.startScreencast, whose frames are acked immediately; the audio of
 * input is Input.dispatchMouseEvent / Input.insertText / Input.dispatchKeyEvent.
 */
class EgoCdpClient(private val port: Int = EgoCdpProtocol.DEFAULT_PORT) {

    private val http = OkHttpClient.Builder()
        .proxySelector(LocalDirectProxySelector)
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .writeTimeout(3, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow(EgoBrowserState())
    val state: StateFlow<EgoBrowserState> = _state.asStateFlow()

    private val nextId = AtomicInteger(1)

    @Volatile
    private var webSocket: WebSocket? = null

    val isSocketOpen: Boolean
        get() = webSocket != null

    private fun spacesFiles(homePath: String): List<File> = listOf(
        File(OmegaBridge.DEFAULT_SHARED_VAULT, "omega_shared/ego_android/spaces.json"),
        File(homePath, ".ego-browser/spaces.json"),
    )

    suspend fun refreshStatus(homePath: String? = null): Boolean = withContext(Dispatchers.IO) {
        val spacesByTargetId: Map<String, String> = if (homePath != null) {
            buildMap {
                spacesFiles(homePath).forEach { spacesFile ->
                    runCatching {
                        if (spacesFile.isFile && spacesFile.canRead()) {
                            putAll(EgoCdpProtocol.parseSpacesJson(spacesFile.readText()))
                        }
                    }
                }
            }
        } else {
            _state.value.spacesByTargetId
        }
        try {
            val versionText = httpText("http://127.0.0.1:$port/json/version")
            if (versionText.isNullOrBlank()) {
                _state.update {
                    it.copy(
                        connected = false,
                        statusMessage = "Chromium 159 is not running on port $port",
                        spacesByTargetId = spacesByTargetId,
                    )
                }
                false
            } else {
                val version = EgoCdpProtocol.parseVersionBrowser(versionText)
                val tabs = EgoCdpProtocol.parseTargetsJson(httpText("http://127.0.0.1:$port/json/list").orEmpty())
                _state.update { current ->
                    val active = tabs.firstOrNull { it.id == current.activeTab?.id } ?: tabs.firstOrNull()
                    current.copy(
                        connected = true,
                        browserVersion = version,
                        tabs = tabs,
                        activeTab = active,
                        statusMessage = null,
                        spacesByTargetId = spacesByTargetId,
                    )
                }
                true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    connected = false,
                    statusMessage = e.message?.takeIf { msg -> msg.isNotBlank() }
                        ?: "Chromium 159 unreachable on port $port",
                    spacesByTargetId = spacesByTargetId,
                )
            }
            false
        }
    }

    suspend fun connectTab(
        tab: EgoTab,
        viewportW: Int = EgoCdpProtocol.DEFAULT_VIEWPORT_WIDTH,
        viewportH: Int = EgoCdpProtocol.DEFAULT_VIEWPORT_HEIGHT,
    ) {
        disconnect()
        _state.update {
            it.copy(
                activeTab = tab,
                frameJpeg = null,
                frameWidth = viewportW,
                frameHeight = viewportH,
                statusMessage = null,
            )
        }
        val listener = object : WebSocketListener() {
            override fun onOpen(socket: WebSocket, response: Response) {
                this@EgoCdpClient.webSocket = socket
                socket.send(EgoCdpProtocol.buildCdpCommand(nextId.getAndIncrement(), "Page.enable"))
                socket.send(EgoCdpProtocol.buildEmulationCommand(nextId.getAndIncrement(), viewportW, viewportH))
                socket.send(
                    EgoCdpProtocol.buildStartScreencastCommand(
                        nextId.getAndIncrement(),
                        viewportW,
                        viewportH,
                    )
                )
                _state.update {
                    it.copy(connected = true, activeTab = tab, statusMessage = null)
                }
            }

            override fun onMessage(socket: WebSocket, text: String) {
                val obj = try {
                    Json.parseToJsonElement(text) as? JsonObject
                } catch (_: Exception) {
                    null
                } ?: return
                val method = (obj["method"] as? JsonPrimitive)?.contentOrNull ?: return
                val params = obj["params"] as? JsonObject
                when (method) {
                    "Page.screencastFrame" -> {
                        val data = (params?.get("data") as? JsonPrimitive)?.contentOrNull
                        val sessionId = params?.get("sessionId").intValue()
                        val metadata = params?.get("metadata") as? JsonObject
                        val deviceWidth = metadata?.get("deviceWidth").intValue()
                        val deviceHeight = metadata?.get("deviceHeight").intValue()
                        if (!data.isNullOrBlank()) {
                            val bytes = try {
                                Base64.decode(data, Base64.DEFAULT)
                            } catch (_: Exception) {
                                null
                            }
                            if (bytes != null) {
                                _state.update { current ->
                                    current.copy(
                                        connected = true,
                                        frameJpeg = bytes,
                                        frameWidth = deviceWidth?.takeIf { it > 0 } ?: current.frameWidth,
                                        frameHeight = deviceHeight?.takeIf { it > 0 } ?: current.frameHeight,
                                    )
                                }
                            }
                        }
                        if (sessionId != null) {
                            socket.send(
                                EgoCdpProtocol.buildScreencastAckCommand(
                                    nextId.getAndIncrement(),
                                    sessionId,
                                )
                            )
                        }
                    }

                    "Page.frameNavigated" -> {
                        val frame = params?.get("frame") as? JsonObject
                        val url = (frame?.get("url") as? JsonPrimitive)?.contentOrNull
                        // Only the main frame carries the address bar URL (subframes have a parentId).
                        if (!url.isNullOrBlank() && frame?.get("parentId") == null) {
                            _state.update { current ->
                                val merged = (current.activeTab?.takeIf { it.id == tab.id } ?: tab).copy(url = url)
                                current.copy(
                                    activeTab = merged,
                                    tabs = current.tabs.map { existing ->
                                        if (existing.id == merged.id) merged else existing
                                    },
                                )
                            }
                        }
                    }
                }
            }

            override fun onFailure(socket: WebSocket, t: Throwable, response: Response?) {
                if (this@EgoCdpClient.webSocket === socket) {
                    this@EgoCdpClient.webSocket = null
                    _state.update {
                        it.copy(
                            connected = false,
                            statusMessage = t.message?.takeIf { msg -> msg.isNotBlank() }
                                ?: "Chrome 159 viewport disconnected",
                        )
                    }
                }
            }

            override fun onClosed(socket: WebSocket, code: Int, reason: String) {
                if (this@EgoCdpClient.webSocket === socket) {
                    this@EgoCdpClient.webSocket = null
                }
            }
        }
        val request = Request.Builder().url(tab.webSocketUrl).build()
        http.newWebSocket(request, listener)
    }

    suspend fun createTab(url: String = "https://duckduckgo.com"): EgoTab? = withContext(Dispatchers.IO) {
        val targetUrl = EgoCdpProtocol.normalizeUrl(url)
        val endpoint = "http://127.0.0.1:$port/json/new?" + URLEncoder.encode(targetUrl, "UTF-8")
        var text: String? = try {
            httpText(endpoint, put = true)
        } catch (_: Exception) {
            null
        }
        if (text.isNullOrBlank()) {
            text = try {
                httpText(endpoint)
            } catch (_: Exception) {
                null
            }
        }
        val created = text?.let { raw ->
            val trimmed = raw.trim()
            val arrayText = if (trimmed.startsWith("[")) trimmed else "[$trimmed]"
            EgoCdpProtocol.parseTargetsJson(arrayText).firstOrNull()
        }
        refreshStatus()
        val tabToConnect = created
            ?: _state.value.tabs.firstOrNull { it.url == targetUrl }
            ?: _state.value.tabs.lastOrNull()
        if (tabToConnect != null) {
            connectTab(tabToConnect)
        }
        tabToConnect
    }

    suspend fun closeTab(tabId: String) {
        val wasActive = _state.value.activeTab?.id == tabId
        withContext(Dispatchers.IO) {
            try {
                httpText("http://127.0.0.1:$port/json/close/" + URLEncoder.encode(tabId, "UTF-8"))
            } catch (_: Exception) {
                null
            }
        }
        if (wasActive) {
            disconnect()
            _state.update { it.copy(activeTab = null, frameJpeg = null) }
        }
        refreshStatus()
        if (wasActive) {
            _state.value.tabs.firstOrNull()?.let { connectTab(it) }
        }
    }

    suspend fun killSpace(tabId: String, spaceName: String, homePath: String) {
        closeTab(tabId)
        withContext(Dispatchers.IO) {
            spacesFiles(homePath).forEach { spacesFile ->
                runCatching {
                    if (spacesFile.isFile) {
                        val parsed = try {
                            Json.parseToJsonElement(spacesFile.readText()) as? JsonObject
                        } catch (_: Exception) {
                            null
                        }
                        if (parsed != null) {
                            val remaining = buildJsonObject {
                                parsed.forEach { (name, value) ->
                                    if (name != spaceName) {
                                        put(name, value)
                                    }
                                }
                            }
                            spacesFile.writeText(remaining.toString())
                        }
                    }
                }
            }
        }
        refreshStatus(homePath)
    }

    fun navigate(url: String) {
        send(
            EgoCdpProtocol.buildCdpCommand(
                nextId.getAndIncrement(),
                "Page.navigate",
                mapOf("url" to JsonPrimitive(EgoCdpProtocol.normalizeUrl(url))),
            )
        )
    }

    fun reload() {
        send(EgoCdpProtocol.buildCdpCommand(nextId.getAndIncrement(), "Page.reload"))
    }

    fun goBack() {
        send(
            EgoCdpProtocol.buildCdpCommand(
                nextId.getAndIncrement(),
                "Runtime.evaluate",
                mapOf("expression" to JsonPrimitive("history.back()")),
            )
        )
    }

    fun tap(x: Int, y: Int) {
        send(EgoCdpProtocol.buildMouseEventCommand(nextId.getAndIncrement(), "mouseMoved", x, y))
        send(EgoCdpProtocol.buildMouseEventCommand(nextId.getAndIncrement(), "mousePressed", x, y))
        send(EgoCdpProtocol.buildMouseEventCommand(nextId.getAndIncrement(), "mouseReleased", x, y))
    }

    fun scroll(x: Int, y: Int, deltaY: Double) {
        send(
            EgoCdpProtocol.buildMouseEventCommand(
                nextId.getAndIncrement(),
                "mouseWheel",
                x,
                y,
                button = "none",
                clickCount = 0,
                deltaY = deltaY,
            )
        )
    }

    fun insertText(text: String) {
        if (text.isEmpty()) return
        send(EgoCdpProtocol.buildInsertTextCommand(nextId.getAndIncrement(), text))
    }

    fun pressEnter() {
        send(
            EgoCdpProtocol.buildKeyEventCommand(
                nextId.getAndIncrement(),
                "keyDown",
                "Enter",
                "Enter",
                windowsVirtualKeyCode = 13,
            )
        )
        send(
            EgoCdpProtocol.buildKeyEventCommand(
                nextId.getAndIncrement(),
                "keyUp",
                "Enter",
                "Enter",
                windowsVirtualKeyCode = 13,
            )
        )
    }

    fun pressBackspace() {
        send(
            EgoCdpProtocol.buildKeyEventCommand(
                nextId.getAndIncrement(),
                "keyDown",
                "Backspace",
                "Backspace",
                windowsVirtualKeyCode = 8,
            )
        )
        send(
            EgoCdpProtocol.buildKeyEventCommand(
                nextId.getAndIncrement(),
                "keyUp",
                "Backspace",
                "Backspace",
                windowsVirtualKeyCode = 8,
            )
        )
    }

    fun disconnect() {
        val socket = webSocket
        webSocket = null
        socket?.close(1000, "ego browser closed")
    }

    private fun send(text: String) {
        webSocket?.send(text)
    }

    private fun httpText(url: String, put: Boolean = false): String? {
        val builder = Request.Builder().url(url)
        val request = if (put) {
            builder.put(ByteArray(0).toRequestBody(null)).build()
        } else {
            builder.get().build()
        }
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            return if (response.isSuccessful) body else null
        }
    }

    private fun JsonElement?.intValue(): Int? {
        val primitive = this as? JsonPrimitive ?: return null
        return primitive.intOrNull ?: primitive.doubleOrNull?.toInt()
    }
}
