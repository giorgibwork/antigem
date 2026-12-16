package ai.antigem.ui.singularity

import ai.antigem.data.automation.AndroidAutomation
import ai.antigem.data.clipboard.SafeClipboard
import ai.antigem.data.intake.KernelRunResult
import ai.antigem.data.intake.OmegaBridge
import ai.antigem.data.intake.OmegaIntake
import ai.antigem.data.netcap.NetStore
import ai.antigem.data.netcap.NetcapManager
import ai.antigem.data.singularity.ApiBlueprint
import ai.antigem.data.singularity.ArsenalHealth
import ai.antigem.data.singularity.ArsenalRun
import ai.antigem.data.singularity.EvolutionCandidate
import ai.antigem.data.singularity.FeralResult
import ai.antigem.data.singularity.GhostScoutResult
import ai.antigem.data.singularity.OmegaClipboardWatcher
import ai.antigem.data.singularity.OmegaLocalGatekeeper
import ai.antigem.data.singularity.OmegaNetcapRipperBridge
import ai.antigem.data.singularity.OmegaSingularityContract
import ai.antigem.data.singularity.OmegaSingularityPrefs
import ai.antigem.data.singularity.OmegaVScreenBridge
import ai.antigem.data.singularity.OmegaVScreenExecutor
import ai.antigem.data.singularity.ScoutCard
import ai.antigem.data.singularity.SniperDeal
import ai.antigem.data.singularity.VScreenJob
import ai.antigem.data.vscreen.VScreen
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// OLED Midnight tokens, matching MissionQueueScreen.kt
private val SingCanvas = Color(0xFF000000)
private val SingSurface1 = Color(0xFF0D1014)
private val SingSurface2 = Color(0xFF141920)
private val SingStroke = Color(0xFF1F2630)
private val SingTextPrimary = Color(0xFFF4F7FA)
private val SingTextSecondary = Color(0xFF9AA7B8)
private val SingTextTertiary = Color(0xFF6E7B8C)
private val SingCyan = Color(0xFF22D3EE)
private val SingEmerald = Color(0xFF10B981)
private val SingAmber = Color(0xFFF59E0B)
private val SingCrimson = Color(0xFFF43F5E)

enum class SingularityTab(val label: String) {
    MIND("Mind"),
    ALIEN("Alien"),
    SNIPER("Sniper"),
    RIPPER("Ripper"),
    GHOST("Ghost"),
    EVOLVE("Evolve")
}

private data class HubData(
    val mindModel: String? = null,
    val scoutCards: List<ScoutCard> = emptyList(),
    val arsenalHealth: ArsenalHealth = ArsenalHealth(),
    val arsenalRuns: List<ArsenalRun> = emptyList(),
    val deals: List<SniperDeal> = emptyList(),
    val blueprints: List<ApiBlueprint> = emptyList(),
    val vscreenJobs: List<VScreenJob> = emptyList(),
    val candidates: List<EvolutionCandidate> = emptyList(),
    val feralResult: FeralResult = FeralResult()
)

/**
 * The OMEGA Singularity OS hub: Wave 1 Mind (scroll-vision, clipboard,
 * distilled mind model, scout cards), Wave 2 Sniper + Ripper (buyer deals
 * with a strict human send gate, captured flows -> scraper blueprints),
 * Wave 3 Ghost + Evolve (virtual screen, Tier-0 gatekeeper, sleep-mode R&D
 * with approve/reject). Every button runs the real kernel command or reads
 * the real kernel file through OmegaSingularityContract.
 */
@Composable
fun OmegaSingularityHub(
    onClose: () -> Unit,
    onOpenInChat: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by OmegaSingularityPrefs.settings.collectAsState()
    val vscreenState by OmegaVScreenBridge.state.collectAsState()
    val netcapState by NetcapManager.state.collectAsState()
    val netRows by NetStore.rows.collectAsState()

    fun paths() = OmegaBridge.resolve(File(OmegaIntake.homePath(context)))

    var tab by remember { mutableStateOf(SingularityTab.MIND) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var data by remember { mutableStateOf(HubData()) }
    var slug by remember { mutableStateOf("") }
    var customTitle by remember { mutableStateOf("") }
    var customBody by remember { mutableStateOf("") }
    var arsenalInput by remember { mutableStateOf("") }
    var ghostPackage by remember { mutableStateOf("com.twitter.android") }
    var ghostGoal by remember { mutableStateOf("") }
    var omInput by remember { mutableStateOf("") }
    var vibeInput by remember { mutableStateOf("") }
    var feralInput by remember { mutableStateOf("") }

    suspend fun reloadAll() {
        val loaded = withContext(Dispatchers.IO) {
            fun readText(file: File): String =
                runCatching { if (file.canRead()) file.readText() else "" }.getOrDefault("")
            val p = paths()
            HubData(
                mindModel = OmegaSingularityContract.formatMindModelContext(
                    readText(OmegaSingularityContract.mindModelFile(p))
                ),
                scoutCards = OmegaSingularityContract.parseScoutCards(
                    readText(OmegaSingularityContract.scoutCardsFile(p))
                ),
                arsenalHealth = OmegaSingularityContract.parseArsenalHealth(
                    readText(OmegaSingularityContract.arsenalHealthFile(p))
                ),
                arsenalRuns = OmegaSingularityContract.parseArsenalHistory(
                    readText(OmegaSingularityContract.arsenalHistoryFile(p))
                ),
                deals = OmegaSingularityContract.parseDeals(
                    readText(OmegaSingularityContract.dealsFile(p))
                ),
                blueprints = OmegaSingularityContract.parseBlueprints(
                    readText(OmegaSingularityContract.ripperBlueprintsFile(p))
                ),
                vscreenJobs = OmegaSingularityContract.parseVScreenJobs(
                    readText(OmegaSingularityContract.vscreenJobsFile(p))
                ),
                candidates = OmegaSingularityContract.parseEvolutionCandidates(
                    readText(OmegaSingularityContract.evolutionCandidatesFile(p))
                ),
                feralResult = OmegaSingularityContract.parseFeralResult(
                    readText(OmegaSingularityContract.arsenalLastRunsFile(p))
                )
            )
        }
        data = loaded
    }

    LaunchedEffect(Unit) { reloadAll() }

    fun runTask(name: String, block: suspend () -> KernelRunResult) {
        if (busy) return
        busy = true
        status = "$name running…"
        scope.launch {
            val result = runCatching { block() }.getOrElse {
                KernelRunResult(false, it.message ?: "$name failed")
            }
            busy = false
            status = result.detail
            reloadAll()
        }
    }

    fun runKernel(name: String, command: String) {
        runTask(name) { OmegaIntake.runKernelCommandSuspend(context, name, command) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SingCanvas)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = SingTextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = "⚡ Singularity OS",
                color = SingTextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(8.dp))
            SingPill(text = "100x Max", color = SingCyan)
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50.dp))
                    .background(SingSurface1)
                    .border(1.dp, SingAmber, RoundedCornerShape(50.dp))
                    .clickable(enabled = !busy) {
                        runKernel("omega-quota-guard", OmegaSingularityContract.buildQuotaGuardCommand(paths(), 5.0))
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ">=5% Shield",
                    color = SingAmber,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50.dp))
                    .background(SingSurface1)
                    .border(1.dp, SingEmerald, RoundedCornerShape(50.dp))
                    .clickable(enabled = !busy) {
                        runKernel("connect-all", OmegaSingularityContract.buildSingularityConnectCommand(paths()))
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Connect All",
                    color = SingEmerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = SingCyan,
                    strokeWidth = 2.dp
                )
            }
            IconButton(onClick = { if (!busy) scope.launch { reloadAll() } }) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Refresh",
                    tint = SingTextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SingularityTab.entries.forEach { entry ->
                val selected = tab == entry
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(if (selected) SingSurface2 else SingSurface1)
                        .border(1.dp, if (selected) SingCyan else SingStroke, RoundedCornerShape(50.dp))
                        .clickable { tab = entry }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = entry.label,
                        color = if (selected) SingTextPrimary else SingTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        status?.let { line ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SingSurface2)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Text(text = line, color = SingCyan, fontSize = 12.sp)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (tab) {
                SingularityTab.MIND -> {
                    SingCard(title = "Scroll-Vision + Clipboard") {
                        SingToggleRow(
                            label = "Scroll-Vision",
                            description = "Reads allowlisted apps (X, Reddit, Chrome…) while you scroll; banking, chats and password apps are never read.",
                            checked = settings.scrollVisionEnabled,
                            onChange = { OmegaSingularityPrefs.setScrollVision(it) }
                        )
                        SingToggleRow(
                            label = "Clipboard autopilot",
                            description = "Copied links and buyer posts are fence-checked and pre-scouted in the background.",
                            checked = settings.clipboardAutopilotEnabled,
                            onChange = { OmegaSingularityPrefs.setClipboardAutopilot(it) }
                        )
                        val a11yRunning = AndroidAutomation.isServiceRunning()
                        Text(
                            text = if (a11yRunning) "Accessibility service: running" else "Accessibility service: not running",
                            color = if (a11yRunning) SingEmerald else SingAmber,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        SingOutlineButton(
                            text = "Enable Accessibility",
                            color = SingCyan,
                            enabled = !busy,
                            onClick = { AndroidAutomation.openAccessibilitySettings(context) }
                        )
                        SingPrimaryButton(text = "Distill & Scout Now", enabled = !busy) {
                            runKernel(
                                "omega-singularity-distill",
                                OmegaSingularityContract.buildMindDistillAndScoutCommand(paths())
                            )
                        }
                        SingOutlineButton(
                            text = "Test clipboard now",
                            color = SingCyan,
                            enabled = !busy,
                            onClick = {
                                val clipText = readClipboardText(context)
                                if (clipText.isBlank()) {
                                    status = "Clipboard is empty or Android blocked the read — copy a link first, then tap again."
                                } else {
                                    OmegaClipboardWatcher.ingestCopiedTextNow(context, clipText)
                                    status = "Clipboard text sent to the local gatekeeper."
                                    scope.launch { reloadAll() }
                                }
                            }
                        )
                        SingOutlineButton(
                            text = "BS X-Ray",
                            color = SingCyan,
                            enabled = !busy,
                            onClick = {
                                val xrayText = readClipboardText(context)
                                    .ifBlank { data.mindModel.orEmpty() }
                                    .trim()
                                if (xrayText.isBlank()) {
                                    status = "BS X-Ray: copy a claim or post first (or distill a Mind Model), then tap again."
                                } else {
                                    runKernel(
                                        "omega-arsenal-verify",
                                        OmegaSingularityContract.buildArsenalVerifyCommand(paths(), xrayText.take(2_000))
                                    )
                                }
                            }
                        )
                    }

                    SingCard(title = "Mind Model (live, ≤1400 chars)") {
                        Text(
                            text = data.mindModel ?: "No MIND_MODEL.md yet. Turn on Scroll-Vision, stop on something worth keeping for 4s, then Distill & Scout.",
                            color = SingTextSecondary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    SingCard(title = "Observational Memory (3-Date + FTS5)") {
                        SingTextField(
                            value = omInput,
                            onValueChange = { omInput = it },
                            placeholder = "Search raw logs / add 3-date observation…"
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SingOutlineButton(
                                text = "3-Date Sync",
                                color = SingCyan,
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    runKernel("omega-om-sync", OmegaSingularityContract.buildOmSyncCommand(paths()))
                                }
                            )
                            SingOutlineButton(
                                text = "Reflect Conflicts",
                                color = SingAmber,
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    runKernel(
                                        "omega-om-reflect",
                                        OmegaSingularityContract.buildOmReflectCommand(paths(), true)
                                    )
                                }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SingOutlineButton(
                                text = "Query FS",
                                color = SingCyan,
                                enabled = !busy && omInput.isNotBlank(),
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    runKernel(
                                        "omega-om-query",
                                        OmegaSingularityContract.buildOmQueryCommand(paths(), omInput.trim())
                                    )
                                }
                            )
                            SingOutlineButton(
                                text = "Observe",
                                color = SingEmerald,
                                enabled = !busy && omInput.isNotBlank(),
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    runKernel(
                                        "omega-om-observe",
                                        OmegaSingularityContract.buildOmObserveCommand(paths(), omInput.trim())
                                    )
                                }
                            )
                        }
                        val omFile = File(paths().sharedRoot, "om/OBSERVATIONS.md")
                        if (omFile.canRead()) {
                            val omTail = runCatching {
                                omFile.readLines().takeLast(8).joinToString("\n")
                            }.getOrDefault("")
                            if (omTail.isNotBlank()) {
                                Text(
                                    text = omTail,
                                    color = SingTextSecondary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }

                    SingCard(title = "Auto-Scout verdicts") {
                        if (data.scoutCards.isEmpty()) {
                            SingEmptyText("No scout cards yet — repos spotted while scrolling land here after a scout.")
                        }
                        data.scoutCards.forEach { card ->
                            val verdictColor = when (card.verdict) {
                                "HIGH_SIGNAL" -> SingEmerald
                                "WATCH" -> SingAmber
                                else -> SingTextSecondary
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = card.repo.ifBlank { card.id },
                                        color = SingTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    SingPill(text = card.verdict.ifBlank { "?" }, color = verdictColor)
                                }
                                if (card.summary.isNotBlank()) {
                                    Text(text = card.summary, color = SingTextSecondary, fontSize = 13.sp)
                                }
                                Text(
                                    text = card.stars?.let { "★ $it" } ?: "stars unverified",
                                    color = SingTextTertiary,
                                    fontSize = 12.sp
                                )
                                SingOutlineButton(
                                    text = "Open in Chat",
                                    color = SingCyan,
                                    enabled = !busy,
                                    onClick = {
                                        onOpenInChat(
                                            "Review scout card ${card.repo} (${card.verdict}): ${card.summary} ${card.url}".trim()
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                SingularityTab.ALIEN -> {
                    SingCard(title = "Apex Engine Health · Alien Space Arsenal") {
                        val apexEngines = listOf(
                            "alien_space" to "Alien Space",
                            "bayesian_engine" to "Bayesian VOI",
                            "decision_engines" to "Decision 8-Pack",
                            "veriharness" to "VeriHarness"
                        )
                        val apexHealthy = apexEngines.count { (name, _) ->
                            data.arsenalHealth.engines.any { it.name == name && it.ok }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SingPill(
                                text = "$apexHealthy/4 ONLINE",
                                color = when {
                                    apexHealthy == 4 -> SingEmerald
                                    apexHealthy > 0 -> SingAmber
                                    else -> SingCrimson
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (apexHealthy == 4) {
                                    "All 4 apex engines live · ${data.arsenalHealth.healthy}/${data.arsenalHealth.total} arsenal"
                                } else {
                                    "Run Verify 4/4 to live-check the apex engines"
                                },
                                color = SingTextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        SingPrimaryButton(text = "Verify 4/4", enabled = !busy) {
                            runKernel(
                                "omega-arsenal-health",
                                OmegaSingularityContract.buildArsenalHealthCommand(paths())
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            apexEngines.chunked(2).forEach { chunk ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    chunk.forEach { (name, label) ->
                                        val ok = data.arsenalHealth.engines.firstOrNull { it.name == name }?.ok
                                        SingPill(
                                            text = label,
                                            color = when (ok) {
                                                true -> SingEmerald
                                                false -> SingCrimson
                                                else -> SingTextSecondary
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        if (data.arsenalHealth.engines.isNotEmpty()) {
                            val enginePills: List<Pair<String, Boolean?>> =
                                data.arsenalHealth.engines.map { it.name to it.ok }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                enginePills.chunked(2).forEach { chunk ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        chunk.forEach { (name, ok) ->
                                            SingPill(
                                                text = name,
                                                color = when (ok) {
                                                    true -> SingEmerald
                                                    false -> SingCrimson
                                                    else -> SingTextSecondary
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SingCard(title = "Vibe-to-Spec & Frustration Shield") {
                        Text(
                            text = "Drop a messy idea or voice vibe and get a Goal-OS command plus BuildPlan. The 5% quota floor guard protects Neon: below 5% remaining it forces the free pool.",
                            color = SingTextSecondary,
                            fontSize = 13.sp
                        )
                        SingTextField(
                            value = vibeInput,
                            onValueChange = { vibeInput = it },
                            placeholder = "Drop messy idea or voice vibe -> Goal-OS + BuildPlan…"
                        )
                        SingPrimaryButton(
                            text = "Vibe -> BuildPlan",
                            enabled = !busy && vibeInput.isNotBlank()
                        ) {
                            runKernel(
                                "omega-vibe-translate",
                                OmegaSingularityContract.buildVibeTranslateCommand(paths(), vibeInput.trim())
                            )
                        }
                        SingOutlineButton(
                            text = "5% Quota Check",
                            color = SingAmber,
                            enabled = !busy,
                            onClick = {
                                runKernel(
                                    "omega-quota-guard-check",
                                    OmegaSingularityContract.buildQuotaGuardCommand(paths(), 5.0)
                                )
                            }
                        )
                    }

                    SingCard(title = "Weapon Input") {
                        SingTextField(
                            value = arsenalInput,
                            onValueChange = { arsenalInput = it },
                            placeholder = "Goal, decision, or claim to stress-test..."
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SingPrimaryButton(
                                text = "⚡ Run Apex Oracle (Move-37 + Bayes + BS-Check)",
                                enabled = !busy && arsenalInput.isNotBlank()
                            ) {
                                runTask("omega-arsenal-apex") {
                                    val p = paths()
                                    val goal = arsenalInput.trim()
                                    val apex = OmegaIntake.runKernelCommandSuspend(
                                        context, "omega-arsenal-apex",
                                        OmegaSingularityContract.buildArsenalApexCommand(p, goal)
                                    )
                                    if (apex.ok) {
                                        apex
                                    } else {
                                        // The live kernel has no standalone `apex` subcommand yet
                                        // (verified in omega_arsenal.py), so compose the same
                                        // oracle from the real engines in sequence.
                                        val alien = OmegaIntake.runKernelCommandSuspend(
                                            context, "omega-arsenal-alien",
                                            OmegaSingularityContract.buildArsenalAlienCommand(p, goal)
                                        )
                                        if (!alien.ok) {
                                            KernelRunResult(false, "Apex Oracle stopped at Alien Space (Move-37): ${alien.detail}")
                                        } else {
                                            val bayes = OmegaIntake.runKernelCommandSuspend(
                                                context, "omega-arsenal-bayes",
                                                OmegaSingularityContract.buildArsenalBayesCommand(p, goal)
                                            )
                                            if (!bayes.ok) {
                                                KernelRunResult(false, "Apex Oracle stopped at Bayesian VOI: ${bayes.detail} (Move-37 already ran)")
                                            } else {
                                                val verify = OmegaIntake.runKernelCommandSuspend(
                                                    context, "omega-arsenal-verify",
                                                    OmegaSingularityContract.buildArsenalVerifyCommand(p, goal)
                                                )
                                                if (verify.ok) {
                                                    KernelRunResult(
                                                        true,
                                                        "Apex Oracle complete: Move-37 + Bayes + BS-Check all ran " +
                                                            "(composed live; standalone apex subcommand not in kernel yet)."
                                                    )
                                                } else {
                                                    KernelRunResult(
                                                        false,
                                                        "Apex Oracle stopped at BS-Check: ${verify.detail} (Move-37 + Bayes already ran)"
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SingOutlineButton(
                                    text = "Alien Space",
                                    color = SingCyan,
                                    enabled = !busy && arsenalInput.isNotBlank(),
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        runKernel(
                                            "omega-arsenal-alien",
                                            OmegaSingularityContract.buildArsenalAlienCommand(paths(), arsenalInput.trim())
                                        )
                                    }
                                )
                                SingOutlineButton(
                                    text = "Bayesian",
                                    color = SingCyan,
                                    enabled = !busy && arsenalInput.isNotBlank(),
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        runKernel(
                                            "omega-arsenal-bayes",
                                            OmegaSingularityContract.buildArsenalBayesCommand(paths(), arsenalInput.trim())
                                        )
                                    }
                                )
                                SingOutlineButton(
                                    text = "BS-Check",
                                    color = SingCyan,
                                    enabled = !busy && arsenalInput.isNotBlank(),
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        runKernel(
                                            "omega-arsenal-verify",
                                            OmegaSingularityContract.buildArsenalVerifyCommand(paths(), arsenalInput.trim())
                                        )
                                    }
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SingOutlineButton(
                                    text = "Ergodicity / EIG",
                                    color = SingCyan,
                                    enabled = !busy && arsenalInput.isNotBlank(),
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        runKernel(
                                            "omega-arsenal-decide",
                                            OmegaSingularityContract.buildArsenalDecideCommand(paths(), "ergodicity")
                                        )
                                    }
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50.dp))
                                    .background(SingSurface2)
                                    .border(1.dp, SingCyan, RoundedCornerShape(50.dp))
                                    .clickable(enabled = !busy) {
                                        runKernel(
                                            "omega-arsenal-crystal",
                                            OmegaSingularityContract.buildArsenalCrystalCommand(paths())
                                        )
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Skill Crystal",
                                    color = SingCyan,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    FeralSwarmCard(
                        goal = feralInput,
                        onGoalChange = { feralInput = it },
                        busy = busy,
                        result = data.feralResult,
                        onRun = {
                            runKernel(
                                "omega-arsenal-feral",
                                OmegaSingularityContract.buildArsenalFeralCommand(
                                    paths(), feralInput.trim(), offline = true
                                )
                            )
                        }
                    )

                    if (data.arsenalRuns.isEmpty()) {
                        SingCard(title = "Recent Oracle Runs") {
                            SingEmptyText("No arsenal runs yet. Fire a weapon above and it lands here.")
                        }
                    } else {
                        Text(
                            text = "Recent Oracle Runs",
                            color = SingTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Cards carry banned defaults, the Move-37 survivor, the Bayesian/ruin-floor verdict and the <24h test whenever the engine reported them.",
                            color = SingTextTertiary,
                            fontSize = 12.sp
                        )
                    }
                    data.arsenalRuns.forEach { run ->
                        SingCard(title = run.headline.ifBlank { run.engine }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SingPill(text = run.engine, color = SingCyan)
                                Spacer(modifier = Modifier.width(8.dp))
                                SingPill(
                                    text = if (run.ok) "OK" else "ERR",
                                    color = if (run.ok) SingEmerald else SingCrimson
                                )
                            }
                            if (run.detail.isNotBlank()) {
                                Text(
                                    text = run.detail,
                                    color = SingTextSecondary,
                                    fontSize = 13.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            SingOutlineButton(
                                text = "Open in Chat",
                                color = SingCyan,
                                enabled = !busy,
                                onClick = {
                                    onOpenInChat(
                                        "Arsenal run ${run.engine} (${if (run.ok) "OK" else "ERR"}): ${run.headline} ${run.detail}".trim()
                                    )
                                }
                            )
                        }
                    }
                }

                SingularityTab.SNIPER -> {
                    SingCard(title = "Deal Sniper") {
                        SingPrimaryButton(text = "Scan Buyers Now", enabled = !busy) {
                            runKernel("omega-deal-scan", OmegaSingularityContract.buildDealScanCommand(paths()))
                        }
                        Text(
                            text = "Paste a buyer post you found anywhere — it becomes a custom deal and gets a live proof built:",
                            color = SingTextSecondary,
                            fontSize = 13.sp
                        )
                        SingTextField(
                            value = customTitle,
                            onValueChange = { customTitle = it },
                            placeholder = "Deal title (e.g. Reddit buyer needs a scraper)"
                        )
                        SingTextField(
                            value = customBody,
                            onValueChange = { customBody = it },
                            placeholder = "Buyer post text…"
                        )
                        SingPrimaryButton(
                            text = "Build 3-Min Live Proof",
                            enabled = !busy && customTitle.isNotBlank() && customBody.isNotBlank()
                        ) {
                            runKernel(
                                "omega-deal-proof-custom",
                                OmegaSingularityContract.buildCustomDealProofCommand(paths(), customTitle.trim(), customBody.trim())
                            )
                        }
                        Text(
                            text = "Sending is always your tap: Copy gives you the 3-line reply, Mark Sent only records that you sent it.",
                            color = SingTextTertiary,
                            fontSize = 12.sp
                        )
                    }

                    if (data.deals.isEmpty()) {
                        SingCard(title = "Ranked deals") {
                            SingEmptyText("No deals yet. Scan buyers, or paste a post above.")
                        }
                    }
                    data.deals.forEach { deal ->
                        SingCard(title = deal.title.ifBlank { deal.id }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SingPill(text = deal.status.ifBlank { "?" }, color = SingAmber)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "score ${deal.score}",
                                    color = SingCyan,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                Text(text = deal.lane, color = SingTextTertiary, fontSize = 12.sp)
                            }
                            Text(
                                text = listOfNotNull(
                                    deal.source.takeIf { it.isNotBlank() },
                                    deal.budgetHint.takeIf { it.isNotBlank() }
                                ).joinToString(" · "),
                                color = SingTextSecondary,
                                fontSize = 13.sp
                            )
                            if (deal.demoPath.isNotBlank()) {
                                Text(
                                    text = deal.demoPath,
                                    color = SingTextTertiary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            if (deal.status != "proof_ready" && deal.status != "dismissed") {
                                SingPrimaryButton(text = "Build Proof", enabled = !busy) {
                                    runKernel(
                                        "omega-deal-proof",
                                        OmegaSingularityContract.buildDealProofCommand(paths(), deal.id)
                                    )
                                }
                            }
                            if (deal.status == "proof_ready") {
                                SingPrimaryButton(text = "Copy 3-Line Reply", enabled = !busy) {
                                    val copied = SafeClipboard.copy(context, "deal-reply", deal.replyDraft)
                                    status = if (copied) "3-line reply copied — paste it yourself when ready."
                                    else "Copy failed (see the error toast)."
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SingOutlineButton(
                                        text = "Mark Sent",
                                        color = SingEmerald,
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            runKernel(
                                                "omega-deal-sent",
                                                OmegaSingularityContract.buildDealStatusCommand(paths(), deal.id, "mark-sent")
                                            )
                                        }
                                    )
                                    SingOutlineButton(
                                        text = "Dismiss",
                                        color = SingCrimson,
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            runKernel(
                                                "omega-deal-dismiss",
                                                OmegaSingularityContract.buildDealStatusCommand(paths(), deal.id, "dismiss")
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                SingularityTab.RIPPER -> {
                    val http2xx = netRows.count { it.isHttp && it.status in 200..299 }
                    SingCard(title = "Netcap Ripper") {
                        Text(
                            text = "Engine: ${netcapState.engine.name} · captured flows: ${netcapState.flows}",
                            color = SingTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "HTTP 2xx flows ready to rip: $http2xx (Network page rows on screen: ${netRows.size})",
                            color = SingTextSecondary,
                            fontSize = 13.sp
                        )
                        SingTextField(
                            value = slug,
                            onValueChange = { slug = it },
                            placeholder = "Slug (optional, e.g. acme-api)"
                        )
                        SingPrimaryButton(text = "Rip Captured Flows → Scraper + Apify Actor", enabled = !busy) {
                            runTask("omega-netcap-rip") {
                                OmegaNetcapRipperBridge.ripCapturedFlows(context, slug.trim())
                            }
                        }
                    }

                    SingCard(title = "Generated blueprints") {
                        if (data.blueprints.isEmpty()) {
                            SingEmptyText("No blueprints yet. Capture some traffic in the Network Interceptor, then rip it.")
                        }
                        data.blueprints.forEach { blueprint ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = blueprint.slug,
                                        color = SingTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    SingPill(text = blueprint.method.ifBlank { "?" }, color = SingCyan)
                                }
                                Text(
                                    text = "${blueprint.host}${blueprint.endpoint} · score ${blueprint.score}",
                                    color = SingTextSecondary,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (blueprint.scraperPath.isNotBlank()) {
                                    Text(
                                        text = blueprint.scraperPath,
                                        color = SingTextTertiary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                if (blueprint.actorDir.isNotBlank()) {
                                    Text(
                                        text = blueprint.actorDir,
                                        color = SingTextTertiary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                SingOutlineButton(
                                    text = "Open in Chat",
                                    color = SingCyan,
                                    enabled = !busy,
                                    onClick = {
                                        onOpenInChat(
                                            "Review ripper blueprint ${blueprint.slug}: scraper ${blueprint.scraperPath}, actor ${blueprint.actorDir}".trim()
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                SingularityTab.GHOST -> {
                    SingCard(title = "Ghost Screen (VScreen)") {
                        Text(
                            text = "State: ${vscreenState.phase.name} · display ${vscreenState.displayId}",
                            color = SingTextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Resolution: ${vscreenState.logicalWidth}×${vscreenState.logicalHeight}" +
                                " · enabled: ${OmegaVScreenBridge.isEnabled(context)}" +
                                vscreenState.message?.let { "\n$it" }.orEmpty(),
                            color = SingTextSecondary,
                            fontSize = 13.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SingPrimaryButton(
                                text = "Start Ghost Screen",
                                enabled = !busy && vscreenState.phase != VScreen.Phase.RUNNING,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (!busy) {
                                    busy = true
                                    status = "Starting ghost screen…"
                                    scope.launch {
                                        val result = OmegaVScreenBridge.ensureRunning(context)
                                        busy = false
                                        status = result.exceptionOrNull()?.message
                                            ?: "Ghost screen running (display ${result.getOrNull()?.displayId})."
                                    }
                                }
                            }
                            SingOutlineButton(
                                text = "Stop Ghost Screen",
                                color = SingCrimson,
                                enabled = !busy && vscreenState.phase != VScreen.Phase.OFF,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (!busy) {
                                        busy = true
                                        scope.launch {
                                            OmegaVScreenBridge.stop()
                                            busy = false
                                            status = "Ghost screen stopped."
                                        }
                                    }
                                }
                            )
                        }
                        SingToggleRow(
                            label = "Local gatekeeper",
                            description = "Tier-0 on-device filter in front of every signal. Sensitive text is always blocked.",
                            checked = settings.localGatekeeperEnabled,
                            onChange = { OmegaSingularityPrefs.setLocalGatekeeper(it) }
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SingPill(text = OmegaLocalGatekeeper.engineStatusLabel(), color = SingEmerald)
                        }
                        Text(
                            text = "Kept ${settings.localKeptCount} · Dropped ${settings.localDroppedCount}",
                            color = SingTextSecondary,
                            fontSize = 13.sp
                        )
                        Text(
                            text = OmegaVScreenBridge.teamStatusLine(),
                            color = SingTextSecondary,
                            fontSize = 13.sp
                        )
                    }

                    SingCard(title = "Ghost Scout (read-only)") {
                        Text(
                            text = "Opens the selected app on the hidden ghost screen and scrolls only — " +
                                "it never taps a button, so it cannot Send, Pay, Post or Delete. Captured posts land in Mind events.",
                            color = SingTextSecondary,
                            fontSize = 13.sp
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "X" to "com.twitter.android",
                                "Reddit" to "com.reddit.frontpage",
                                "Chrome" to "com.android.chrome"
                            ).forEach { (label, pkg) ->
                                val selected = ghostPackage == pkg
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50.dp))
                                        .background(if (selected) SingSurface2 else SingSurface1)
                                        .border(1.dp, if (selected) SingCyan else SingStroke, RoundedCornerShape(50.dp))
                                        .clickable(enabled = !busy) { ghostPackage = pkg }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) SingTextPrimary else SingTextSecondary,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                        Text(
                            text = ghostPackage,
                            color = SingTextTertiary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        SingTextField(
                            value = ghostGoal,
                            onValueChange = { ghostGoal = it },
                            placeholder = "Scout goal (e.g. find buyer posts with budgets)…"
                        )
                        SingPrimaryButton(
                            text = "Run Ghost Scout",
                            enabled = !busy && ghostGoal.isNotBlank()
                        ) {
                            if (!busy) {
                                busy = true
                                status = "Ghost Scout running on the hidden screen… (scroll-only, read-only)"
                                val pkg = ghostPackage
                                val goal = ghostGoal.trim()
                                scope.launch {
                                    val result = runCatching {
                                        OmegaVScreenExecutor.runGhostScout(context, pkg, goal)
                                    }.getOrElse {
                                        GhostScoutResult(false, 0, "Ghost Scout failed: ${it.message ?: "unknown error"}")
                                    }
                                    busy = false
                                    status = result.summary
                                    reloadAll()
                                }
                            }
                        }
                    }

                    SingCard(title = "VScreen scout jobs") {
                        if (data.vscreenJobs.isEmpty()) {
                            SingEmptyText("No ghost jobs queued. Jobs the kernel enqueues appear here with their capture counts.")
                        }
                        data.vscreenJobs.forEach { job ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = job.goal.ifBlank { job.id },
                                        color = SingTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    SingPill(text = job.status.ifBlank { "?" }, color = SingCyan)
                                }
                                Text(
                                    text = "${job.kind} · ${job.targetPackage} · captured ${job.itemsCaptured}",
                                    color = SingTextSecondary,
                                    fontSize = 13.sp
                                )
                                if (job.summary.isNotBlank()) {
                                    Text(text = job.summary, color = SingTextTertiary, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                SingularityTab.EVOLVE -> {
                    FeralSwarmCard(
                        goal = feralInput,
                        onGoalChange = { feralInput = it },
                        busy = busy,
                        result = data.feralResult,
                        onRun = {
                            runKernel(
                                "omega-arsenal-feral",
                                OmegaSingularityContract.buildArsenalFeralCommand(
                                    paths(), feralInput.trim(), offline = true
                                )
                            )
                        }
                    )
                    SingCard(title = "Artifact Sandbox & Step-Replay Diff") {
                        Text(
                            text = "Every agent run executes in isolated \$TMPDIR sub-sandboxes, so artifacts never pollute the real tree. Step-replay re-runs a recorded trajectory and diffs it bit-exact against the original.",
                            color = SingTextSecondary,
                            fontSize = 13.sp
                        )
                        SingOutlineButton(
                            text = "Sandbox Status",
                            color = SingCyan,
                            enabled = !busy,
                            onClick = {
                                runKernel(
                                    "omega-sandbox-status",
                                    OmegaSingularityContract.buildSandboxStatusCommand(paths())
                                )
                            }
                        )
                        SingPrimaryButton(text = "Verify Sandbox & Replay", enabled = !busy) {
                            runKernel(
                                "omega-sandbox-selftest",
                                OmegaSingularityContract.buildSandboxSelftestCommand(paths())
                            )
                        }
                    }

                    SingCard(title = "Sleep-Mode R&D (Self-Evolve)") {
                        SingToggleRow(
                            label = "Sleep mode",
                            description = "Every 6 hours on charge + unmetered network: research, build and verify upgrades overnight. Nothing applies without your Approve.",
                            checked = settings.sleepModeEnabled,
                            onChange = { OmegaSingularityPrefs.setSleepMode(it) }
                        )
                        SingPrimaryButton(text = "Run R&D Sprint Now", enabled = !busy) {
                            runKernel("omega-singularity-sleep", OmegaSingularityContract.buildSleepRunCommand(paths()))
                        }
                    }

                    SingCard(title = "Staged upgrades") {
                        if (data.candidates.isEmpty()) {
                            SingEmptyText("No candidates yet. Run an R&D sprint and the prosecutor-verified upgrades land here.")
                        }
                        data.candidates.forEach { candidate ->
                            val verdictColor = when (candidate.verdict.uppercase()) {
                                "PASS" -> SingEmerald
                                "WARN" -> SingAmber
                                else -> SingTextSecondary
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = candidate.name.ifBlank { candidate.id },
                                        color = SingTextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    SingPill(
                                        text = candidate.verdict.ifBlank { "?" },
                                        color = verdictColor
                                    )
                                }
                                Text(
                                    text = "${candidate.status} · tests passed: ${candidate.testsPassed} · duration ${candidate.durationMs} ms",
                                    color = SingTextSecondary,
                                    fontSize = 13.sp
                                )
                                if (candidate.summary.isNotBlank()) {
                                    Text(text = candidate.summary, color = SingTextSecondary, fontSize = 13.sp)
                                }
                                if (candidate.integrationPlan.isNotBlank()) {
                                    Text(
                                        text = candidate.integrationPlan,
                                        color = SingTextTertiary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SingPrimaryButton(
                                        text = "Approve",
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        runKernel(
                                            "omega-evolve-approve",
                                            OmegaSingularityContract.buildEvolutionActionCommand(paths(), candidate.id, true)
                                        )
                                    }
                                    SingOutlineButton(
                                        text = "Reject",
                                        color = SingCrimson,
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            runKernel(
                                                "omega-evolve-reject",
                                                OmegaSingularityContract.buildEvolutionActionCommand(paths(), candidate.id, false)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun readClipboardText(context: Context): String {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        ?: return ""
    val clip = runCatching { clipboard.primaryClip }.getOrNull() ?: return ""
    return (0 until clip.itemCount)
        .mapNotNull { clip.getItemAt(it).text?.toString() }
        .joinToString("\n")
        .trim()
}

@Composable
private fun FeralSwarmCard(
    goal: String,
    onGoalChange: (String) -> Unit,
    busy: Boolean,
    result: FeralResult,
    onRun: () -> Unit
) {
    SingCard(title = "Feral 100x Swarm") {
        Text(
            text = "Room 1 fires 4 feral generators with zero prosecutor constraints (offline, $0); Room 2's cold guillotine mechanically kills consensus, math lies and ruin plays, then Decision-2 picks the proven winner.",
            color = SingTextSecondary,
            fontSize = 13.sp
        )
        SingTextField(
            value = goal,
            onValueChange = onGoalChange,
            placeholder = "Goal for the swarm…"
        )
        SingPrimaryButton(text = "⚡ Feral 100x Swarm", enabled = !busy && goal.isNotBlank()) {
            onRun()
        }
        if (result.provenWinnerGenerator.isBlank() && result.unaskedTag.isBlank() && result.firedCount == 0) {
            SingEmptyText("No swarm run yet. Fire one — proven winner, unasked survivor and fired count land here.")
        } else {
            if (result.provenWinnerGenerator.isNotBlank()) {
                Text(
                    text = "Proven Winner · ${result.provenWinnerGenerator}",
                    color = SingTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                if (result.provenWinnerText.isNotBlank()) {
                    Text(
                        text = result.provenWinnerText,
                        color = SingTextSecondary,
                        fontSize = 13.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (result.unaskedTag.isNotBlank()) {
                Text(
                    text = "Unasked 100x Survivor",
                    color = SingEmerald,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = result.unaskedTag,
                    color = SingTextSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SingPill(text = "Fired by Guillotine: ${result.firedCount}", color = SingAmber)
                if (result.mode.isNotBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    SingPill(text = result.mode, color = SingTextSecondary)
                }
            }
        }
    }
}

@Composable
private fun SingCard(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SingSurface1,
        border = BorderStroke(1.dp, SingStroke),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                color = SingTextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
private fun SingPill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(50.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text = text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SingToggleRow(
    label: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, color = SingTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(text = description, color = SingTextSecondary, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SingPrimaryButton(
    text: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = SingCyan,
            contentColor = Color.Black,
            disabledContainerColor = SingSurface2,
            disabledContentColor = SingTextTertiary
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
    ) {
        Text(text = text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SingOutlineButton(
    text: String,
    color: Color,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        border = BorderStroke(1.dp, color),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = SingSurface2,
            contentColor = color,
            disabledContainerColor = SingSurface2,
            disabledContentColor = SingTextTertiary
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
    ) {
        Text(text = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SingTextField(value: String, onValueChange: (String) -> Unit, placeholder: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SingSurface2)
            .border(1.dp, SingStroke, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 2.dp)
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(color = SingTextPrimary, fontSize = 14.sp),
            cursorBrush = SolidColor(SingCyan),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(text = placeholder, color = SingTextTertiary, fontSize = 14.sp)
                    }
                    innerTextField()
                }
            }
        )
    }
}

@Composable
private fun SingEmptyText(text: String) {
    Text(text = text, color = SingTextTertiary, fontSize = 13.sp)
}
