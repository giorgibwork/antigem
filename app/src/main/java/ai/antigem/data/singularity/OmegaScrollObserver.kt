package ai.antigem.data.singularity

import android.content.Context
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import ai.antigem.data.automation.AutomationAccessibilityService
import ai.antigem.data.intake.OmegaBridge
import ai.antigem.data.intake.OmegaIntake
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.ArrayDeque

/**
 * Wave 1 Scroll-Vision: when the user stops scrolling in an allowlisted app
 * for [OmegaSingularityContract.MIN_DWELL_MS], reads the visible text,
 * runs it through the sensitive fence and the local gatekeeper, and appends
 * kept signals to the mind events file. REPO / MONEY_BUYER signals (or a long
 * dwell) kick off distill + scout, rate-limited to once per 90s.
 * Password fields are skipped node by node, so a password can never be read.
 */
object OmegaScrollObserver {
    private const val MAX_NODES = 120
    private const val MAX_RECENT_HASHES = 50
    private const val AUTO_SCOUT_INTERVAL_MS = 90_000L
    private const val BURST_RESET_MS = 10_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recentHashes = ArrayDeque<String>()

    @Volatile private var pendingJob: Job? = null
    @Volatile private var burstStartMs = 0L
    @Volatile private var lastEventMs = 0L
    @Volatile private var lastAutoScoutMs = 0L

    fun onAccessibilityEvent(service: AutomationAccessibilityService, event: AccessibilityEvent) {
        val settings = OmegaSingularityPrefs.settings.value
        if (!settings.scrollVisionEnabled) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isEmpty()) return
        if (!OmegaSingularityContract.isScrollPackageAllowed(pkg, settings.allowlistPackages)) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> Unit
            else -> return
        }
        val now = System.currentTimeMillis()
        if (burstStartMs == 0L || now - lastEventMs > BURST_RESET_MS) burstStartMs = now
        lastEventMs = now
        // X captures instantly (350ms settle, user's choice); every other app keeps the 4s dwell proof.
        val instant = OmegaSingularityContract.isInstantCapturePackage(pkg)
        val waitMs = if (instant) OmegaSingularityContract.INSTANT_CAPTURE_MS else OmegaSingularityContract.MIN_DWELL_MS
        pendingJob?.cancel()
        pendingJob = scope.launch {
            delay(waitMs)
            val dwellRaw = (lastEventMs - burstStartMs).coerceAtLeast(waitMs)
            val dwellMs = if (instant) {
                dwellRaw.coerceAtMost(OmegaSingularityContract.MAX_DWELL_MS)
            } else {
                OmegaSingularityContract.clampDwellMs(dwellRaw) ?: OmegaSingularityContract.MIN_DWELL_MS
            }
            capture(service, pkg, dwellMs)
        }
    }

    private suspend fun capture(service: AutomationAccessibilityService, pkg: String, dwellMs: Long) {
        val settings = OmegaSingularityPrefs.settings.value
        if (!settings.scrollVisionEnabled) return
        val root = try {
            service.rootInActiveWindow
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        } ?: return
        // The user may have moved on during the dwell: re-check the app on screen.
        val rootPkg = root.packageName?.toString().orEmpty()
        if (rootPkg.isNotEmpty() &&
            !OmegaSingularityContract.isScrollPackageAllowed(rootPkg, settings.allowlistPackages)
        ) return

        val text = runCatching { collectVisibleText(root) }.getOrDefault("")
        if (text.isBlank()) return
        if (OmegaSingularityContract.detectSensitiveReason(text) != null) return
        val verdict = OmegaLocalGatekeeper.evaluate(text, "scroll", dwellMs)
        if (!verdict.keep) return

        val hash = OmegaSingularityContract.textHash(text)
        synchronized(recentHashes) {
            if (hash in recentHashes) return
            recentHashes.addLast(hash)
            while (recentHashes.size > MAX_RECENT_HASHES) recentHashes.removeFirst()
        }

        val context: Context = service
        val paths = OmegaBridge.resolve(File(OmegaIntake.homePath(context)))
        val url = Regex("""https?://[^\s"'<>]+""").find(text)?.value?.trimEnd('.', ',', ';', ':', ')') ?: ""
        val line = JSONObject()
            .put("ts", System.currentTimeMillis() / 1000.0)
            .put("source", "scroll")
            .put("package", pkg)
            .put("text", text.take(2_000))
            .put("url", url)
            .put("dwell_ms", dwellMs)
            .put("signal", verdict.category)
            .put("classification", verdict.category)
            .put("score", verdict.score)
            .put("text_hash", hash)
            .put("hash", hash)
            .toString()
        try {
            val file = OmegaSingularityContract.mindEventsFile(paths)
            file.parentFile?.mkdirs()
            file.appendText(line + "\n")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            return
        }

        val wantsScout = verdict.category == "REPO" || verdict.category == "MONEY_BUYER" ||
            dwellMs >= OmegaSingularityContract.AUTO_SCOUT_DWELL_MS
        if (!wantsScout) return
        val now = System.currentTimeMillis()
        synchronized(this) {
            if (now - lastAutoScoutMs < AUTO_SCOUT_INTERVAL_MS) return
            lastAutoScoutMs = now
        }
        runCatching {
            OmegaIntake.runKernelCommandSuspend(
                context, "omega-singularity-scout",
                OmegaSingularityContract.buildMindDistillAndScoutCommand(paths)
            )
        }
    }

    /**
     * Viewport-centered post text under [root]: screen bounds come from
     * [root]'s own bounds (1080x2400 fallback), subtrees rooted at password
     * nodes are never entered, and the pure-JVM
     * [OmegaSingularityContract.filterViewportLines] strips the top bars /
     * bottom nav band and chrome labels so the focused post survives.
     */
    private fun collectVisibleText(root: AccessibilityNodeInfo): String {
        val rootRect = Rect()
        runCatching { root.getBoundsInScreen(rootRect) }
        val screenHeight = if (rootRect.height() > 0) rootRect.height() else 2_400
        val nodes = mutableListOf<ViewportTextNode>()
        var visited = 0
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        while (stack.isNotEmpty() && visited < MAX_NODES) {
            val node = stack.removeLast()
            visited++
            if (node.isPassword) continue
            val rect = Rect()
            runCatching { node.getBoundsInScreen(rect) }
            val top: Int
            val bottom: Int
            if (rect.width() == 0 && rect.height() == 0) {
                // No layout bounds reported: treat as centered so real text
                // is kept and the viewport filter still drops chrome labels.
                top = screenHeight / 2
                bottom = top + 1
            } else {
                top = rect.top
                bottom = rect.bottom
            }
            val text = node.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) nodes.add(ViewportTextNode(text, top, bottom))
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            if (desc.isNotEmpty() && desc != text) nodes.add(ViewportTextNode(desc, top, bottom))
            for (i in node.childCount - 1 downTo 0) {
                node.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return OmegaSingularityContract.filterViewportLines(nodes, screenHeight).trim()
    }
}
