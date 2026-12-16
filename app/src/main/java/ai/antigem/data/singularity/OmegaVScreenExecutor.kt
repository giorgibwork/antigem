package ai.antigem.data.singularity

import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.BatteryManager
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import ai.antigem.data.automation.AutomationAccessibilityService
import ai.antigem.data.intake.OmegaBridge
import ai.antigem.data.intake.OmegaIntake
import ai.antigem.data.vscreen.VScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.ArrayDeque
import java.util.Locale

/** Outcome of one Ghost Scout run: whether anything was captured, how much, and the honest summary. */
data class GhostScoutResult(
    val ok: Boolean,
    val itemsCaptured: Int,
    val summary: String
)

/**
 * Real read-only Ghost Second-Phone executor. It opens an allowlisted app on
 * the hidden virtual display ([VScreen]), reads the visible post text from
 * that display's accessibility windows, scrolls with vertical swipe gestures
 * only, and appends kept snippets to the mind events file.
 *
 * Hard safety guard: allowlisted packages only
 * ([OmegaSingularityContract.isScrollPackageAllowed]) and read-only kinds
 * ([READ_ONLY_KINDS]) only. This object NEVER dispatches a tap or click on
 * any button — the only gesture it can send is a vertical scroll swipe, so
 * it cannot accidentally tap Send, Pay, Post or Delete. Password subtrees
 * are never entered, and every captured block passes the sensitive-text
 * fence plus [OmegaLocalGatekeeper] before it is stored.
 */
object OmegaVScreenExecutor {

    /** Mirrors ALLOWED_KINDS in the kernel's vscreen_missions.py. */
    val READ_ONLY_KINDS: Set<String> = setOf("FEED_SCOUT", "APP_CAPTURE", "URL_AUDIT")

    private const val KIND = "FEED_SCOUT"
    private const val MAX_NODES = 120
    private const val FALLBACK_WIDTH = 1080
    private const val FALLBACK_HEIGHT = 2400

    fun isReadOnlyKind(kind: String): Boolean =
        kind.trim().uppercase(Locale.US) in READ_ONLY_KINDS

    /**
     * Runs one scroll-only scout of [targetPackage] on the ghost screen.
     * Returns an honest failure result (never a crash) when accessibility,
     * the virtual screen, or the target app is unavailable.
     */
    suspend fun runGhostScout(
        context: Context,
        targetPackage: String,
        goal: String,
        maxSteps: Int = 5
    ): GhostScoutResult = withContext(Dispatchers.IO) {
        val pkg = targetPackage.trim()
        val scoutGoal = goal.trim()
        if (!isReadOnlyKind(KIND)) {
            return@withContext GhostScoutResult(false, 0, "Ghost Scout refused: kind $KIND is not read-only.")
        }
        // Battery guard: pause under 20% before opening anything.
        val battery = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val capacity = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (OmegaSingularityContract.isBatteryTooLow(capacity)) {
            return@withContext GhostScoutResult(
                false, 0,
                "Ghost Scout paused: battery below 20%. Charge past 20% and run again."
            )
        }
        if (!OmegaSingularityContract.isScrollPackageAllowed(pkg)) {
            return@withContext GhostScoutResult(
                false, 0,
                "Ghost Scout refused: '$pkg' is not an allowlisted read-only target " +
                    "(X, Reddit, Chrome, Brave, YouTube, Firefox, LinkedIn). Nothing was opened or tapped."
            )
        }
        if (scoutGoal.isBlank()) {
            return@withContext GhostScoutResult(false, 0, "Ghost Scout refused: the goal is empty.")
        }

        val service = AutomationAccessibilityService.instance
            ?: return@withContext GhostScoutResult(
                false, 0,
                "Ghost Scout stopped: the Accessibility service is not running. " +
                    "Enable AntiGem Android Automation in Accessibility settings, then run Ghost Scout again."
            )

        val ensured = try {
            VScreen.ensureRunning(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext GhostScoutResult(
                false, 0,
                "Ghost Scout stopped: the virtual (ghost) screen could not start " +
                    "(${e.message ?: e.javaClass.simpleName}). It needs shell, Shizuku or root access. Nothing was tapped."
            )
        }
        val startError = ensured.exceptionOrNull()
        if (startError != null || ensured.getOrNull() == null) {
            return@withContext GhostScoutResult(
                false, 0,
                "Ghost Scout stopped: the virtual (ghost) screen could not start " +
                    "(${startError?.message ?: "unknown error"}). It needs shell, Shizuku or root access. Nothing was tapped."
            )
        }
        val displayId = ensured.getOrThrow().displayId
        if (displayId < 0) {
            return@withContext GhostScoutResult(
                false, 0,
                "Ghost Scout stopped: the virtual screen is running but reports no display id. Nothing was tapped."
            )
        }

        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: return@withContext GhostScoutResult(
                false, 0,
                "Ghost Scout stopped: no launchable activity found for $pkg (is it installed?). Nothing was tapped."
            )

        val launchCode = try {
            runCatching { VScreen.pullOver(pkg) }
            VScreen.launch(intent)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext GhostScoutResult(
                false, 0,
                "Ghost Scout stopped: launching $pkg on the ghost screen failed " +
                    "(${e.message ?: e.javaClass.simpleName}). Nothing was tapped."
            )
        }
        if (launchCode < 0) {
            return@withContext GhostScoutResult(
                false, 0,
                "Ghost Scout stopped: Android refused to start $pkg on the ghost screen (result $launchCode). Nothing was tapped."
            )
        }
        runCatching { VScreen.keepOnVirtual(pkg) }

        val paths = OmegaBridge.resolve(File(OmegaIntake.homePath(context)))
        val eventsFile = OmegaSingularityContract.mindEventsFile(paths)
        val steps = maxSteps.coerceIn(1, 10)
        val seenHashes = mutableSetOf<String>()
        var captured = 0
        var stepsRun = 0

        for (step in 1..steps) {
            stepsRun = step
            // Let the freshly launched / freshly scrolled content settle.
            delay(1_200)
            try {
                service.awaitIdle(quietMs = 350L, maxMs = 1_500L, displayId = displayId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Settle-wait is best effort; a failed wait must not abort the scout.
            }

            val state = VScreen.state.value
            val screenHeight = state.logicalHeight.takeIf { it > 0 } ?: FALLBACK_HEIGHT
            val roots = windowsOnDisplay(service, displayId).mapNotNull { window ->
                runCatching { window.root }.getOrNull()
            }
            for (root in roots) {
                val text = runCatching { collectViewportText(root, screenHeight) }.getOrDefault("")
                if (text.isBlank()) continue
                if (OmegaSingularityContract.detectSensitiveReason(text) != null) continue
                val verdict = OmegaLocalGatekeeper.evaluate(text, "ghost_scout", 5_000L)
                if (!verdict.keep) continue
                val hash = OmegaSingularityContract.textHash(text)
                if (!seenHashes.add(hash)) continue
                val url = Regex("""https?://[^\s"'<>]+""").find(text)?.value
                    ?.trimEnd('.', ',', ';', ':', ')') ?: ""
                val line = JSONObject()
                    .put("ts", System.currentTimeMillis() / 1000.0)
                    .put("source", "ghost_scout")
                    .put("package", pkg)
                    .put("text", text.take(2_000))
                    .put("url", url)
                    .put("goal", scoutGoal)
                    .put("signal", verdict.category)
                    .put("classification", verdict.category)
                    .put("score", verdict.score)
                    .put("text_hash", hash)
                    .put("hash", hash)
                    .toString()
                try {
                    eventsFile.parentFile?.mkdirs()
                    eventsFile.appendText(line + "\n")
                    captured++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // One unwritable snippet must not lose the rest of the run.
                }
            }

            if (step < steps) {
                // Scroll-only: a vertical swipe can move a feed, it can never
                // press Send, Pay, Post, Delete or any other button.
                val current = VScreen.state.value
                val w = current.logicalWidth.takeIf { it > 0 } ?: FALLBACK_WIDTH
                val h = current.logicalHeight.takeIf { it > 0 } ?: FALLBACK_HEIGHT
                val path = Path().apply {
                    moveTo(w * 0.5f, h * 0.75f)
                    lineTo(w * 0.5f, h * 0.28f)
                }
                try {
                    service.gesture(path, 320L, displayId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Scroll is best effort; unreadable further steps just capture nothing new.
                }
            }
        }

        val completionNote = recordCompletion(context, paths, pkg, scoutGoal, captured)
        val summary = buildString {
            append("Ghost Scout ")
            append(if (captured > 0) "captured $captured item(s)" else "finished with 0 items")
            append(" from $pkg in $stepsRun step(s) on the hidden screen (scroll-only, read-only).")
            if (captured == 0) {
                append(" No readable post text settled in the viewport — the app may need a signed-in session or a few more steps.")
            }
            append(" ")
            append(completionNote)
        }
        GhostScoutResult(ok = captured > 0, itemsCaptured = captured, summary = summary)
    }

    /**
     * Enqueues the run in vscreen_missions.py, then completes that job with
     * the capture count. Best effort bookkeeping: the kernel result carries
     * no job id, so the queued job is located in the kernel jobs file
     * (`vscreen/jobs.json` under the shared root) by kind/package/goal.
     */
    private suspend fun recordCompletion(
        context: Context,
        paths: ai.antigem.data.intake.OmegaBridgePaths,
        pkg: String,
        goal: String,
        captured: Int
    ): String {
        val enqueued = try {
            OmegaIntake.runKernelCommandSuspend(
                context, "omega-ghost-scout-enqueue",
                OmegaSingularityContract.buildVScreenEnqueueCommand(paths, KIND, pkg, goal)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return "Job record failed (${e.message ?: e.javaClass.simpleName}); captured items are already in Mind events."
        }
        if (!enqueued.ok) {
            return "Job enqueue was refused by the kernel (${enqueued.detail}); captured items are already in Mind events."
        }
        val jobId = findQueuedJobId(paths, pkg, goal)
            ?: return "Job queued in vscreen_missions.py; completion id lookup missed, so the job stays queued for the kernel."
        val completed = try {
            OmegaIntake.runKernelCommandSuspend(
                context, "omega-ghost-scout-complete",
                OmegaSingularityContract.buildVScreenCompleteCommand(
                    paths, jobId, captured,
                    "Ghost Scout captured $captured item(s) from $pkg (scroll-only, read-only)."
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return "Job $jobId completion record failed (${e.message ?: e.javaClass.simpleName})."
        }
        return if (completed.ok) {
            "Job $jobId recorded complete in vscreen_missions.py."
        } else {
            "Job $jobId completion record failed (${completed.detail})."
        }
    }

    private fun findQueuedJobId(
        paths: ai.antigem.data.intake.OmegaBridgePaths,
        pkg: String,
        goal: String
    ): String? = runCatching {
        val file = File(File(paths.sharedRoot, "vscreen"), "jobs.json")
        if (!file.canRead()) return@runCatching null
        val text = file.readText().trim()
        if (text.isEmpty()) return@runCatching null
        val array = if (text.startsWith("[")) JSONArray(text) else JSONObject(text).optJSONArray("jobs")
        if (array == null) return@runCatching null
        for (i in array.length() - 1 downTo 0) {
            val job = array.optJSONObject(i) ?: continue
            if (job.optString("kind") == KIND &&
                job.optString("target_package") == pkg &&
                job.optString("goal") == goal &&
                job.optString("status") == "queued"
            ) {
                return@runCatching job.optString("id").takeIf { it.isNotBlank() }
            }
        }
        null
    }.getOrNull()

    /** Windows on [displayId] only (Android 11+); deliberately never falls back to the user's screen. */
    private fun windowsOnDisplay(
        service: AutomationAccessibilityService,
        displayId: Int
    ): List<AccessibilityWindowInfo> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return service.windows.filter { it.displayId == displayId }
    }

    /** Same viewport isolation as the scroll observer: password subtrees are never entered. */
    private fun collectViewportText(root: AccessibilityNodeInfo, screenHeight: Int): String {
        val rootRect = Rect()
        runCatching { root.getBoundsInScreen(rootRect) }
        val height = if (rootRect.height() > 0) rootRect.height() else screenHeight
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
                top = height / 2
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
        return OmegaSingularityContract.filterViewportLines(nodes, height).trim()
    }
}
