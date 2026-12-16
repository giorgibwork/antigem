package ai.antigem.data.singularity

import android.content.ClipboardManager
import android.content.Context
import ai.antigem.data.intake.OmegaBridge
import ai.antigem.data.intake.OmegaIntake
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/**
 * Wave 1 clipboard autopilot: a copied repo link or buyer post is
 * fence-checked, gatekept and written as a mind event, then pre-scouted in
 * the background — before the user even opens AntiGem. Sensitive clips
 * (Android's IS_SENSITIVE flag, keys, OTPs, cards, IBANs, passwords) are
 * skipped silently. Android 10+ restricts background clipboard reads, so
 * registration failures are swallowed and the Hub's manual ingest
 * ([ingestCopiedTextNow]) remains the reliable path.
 */
object OmegaClipboardWatcher {
    private const val AUTO_SCOUT_INTERVAL_MS = 30_000L
    private const val CLIPBOARD_DWELL_MS = 10_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var listener: ClipboardManager.OnPrimaryClipChangedListener? = null

    @Volatile private var lastHash: String? = null
    @Volatile private var lastAutoScoutMs = 0L

    fun start(context: Context) {
        if (listener != null) return
        val app = context.applicationContext
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val changed = object : ClipboardManager.OnPrimaryClipChangedListener {
            override fun onPrimaryClipChanged() {
                scope.launch { handlePrimaryClip(app) }
            }
        }
        listener = changed
        try {
            clipboard.addPrimaryClipChangedListener(changed)
        } catch (e: SecurityException) {
            // Android 10+ background restriction: the Hub's manual ingest still works.
        } catch (e: Exception) {
            if (e is CancellationException) throw e
        }
    }

    /** Manual trigger (Singularity Hub "test clipboard now"): same fences, fired on demand. */
    fun ingestCopiedTextNow(context: Context, text: String) {
        val app = context.applicationContext
        scope.launch { ingestText(app, text) }
    }

    private suspend fun handlePrimaryClip(app: Context) {
        if (!OmegaSingularityPrefs.settings.value.clipboardAutopilotEnabled) return
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = try {
            clipboard.primaryClip
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        } ?: return
        val sensitive = runCatching {
            clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE")
        }.getOrNull() == true
        if (sensitive) return
        val text = (0 until clip.itemCount)
            .mapNotNull { clip.getItemAt(it).text?.toString() }
            .joinToString("\n")
            .trim()
        if (text.isEmpty()) return
        ingestText(app, text)
    }

    private suspend fun ingestText(context: Context, rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        if (OmegaSingularityContract.detectSensitiveReason(text) != null) return
        val verdict = OmegaLocalGatekeeper.evaluate(text, "clipboard", CLIPBOARD_DWELL_MS)
        if (!verdict.keep) return

        val hash = OmegaSingularityContract.textHash(text)
        if (hash == lastHash) return
        lastHash = hash

        val paths = OmegaBridge.resolve(File(OmegaIntake.homePath(context)))
        val url = Regex("""https?://[^\s"'<>]+""").find(text)?.value?.trimEnd('.', ',', ';', ':', ')') ?: ""
        val line = JSONObject()
            .put("ts", System.currentTimeMillis() / 1000.0)
            .put("source", "clipboard")
            .put("package", "clipboard")
            .put("text", text.take(2_000))
            .put("url", url)
            .put("dwell_ms", CLIPBOARD_DWELL_MS)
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

        val now = System.currentTimeMillis()
        synchronized(this) {
            if (now - lastAutoScoutMs < AUTO_SCOUT_INTERVAL_MS) return
            lastAutoScoutMs = now
        }
        // Decision-2 pre-screen (0 output tokens): only clips the judge
        // scores as directly useful earn the expensive scout run. Offline
        // or keyless verdicts fail open (kept), preserving prior behavior;
        // the sensitive/gatekeeper fences above always ran first.
        val keep = runCatching {
            OmegaIntake.runKernelCommandSuspend(
                context, "omega-singularity-clip-prescreen",
                OmegaSingularityContract.buildPrescreenCommand(paths, text.take(2_000))
            )
            val verdictText = runCatching {
                val f = OmegaSingularityContract.arsenalLastRunsFile(paths)
                if (f.canRead()) f.readText() else ""
            }.getOrDefault("")
            OmegaSingularityContract.parsePrescreenVerdict(verdictText, hash)
        }.getOrDefault(true)
        if (!keep) return
        runCatching {
            OmegaIntake.runKernelCommandSuspend(
                context, "omega-singularity-clip-scout",
                OmegaSingularityContract.buildMindDistillAndScoutCommand(paths)
            )
        }
    }
}
