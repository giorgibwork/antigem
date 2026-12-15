package ai.antigem.ui.missions

import ai.antigem.data.intake.ClaimReceipt
import ai.antigem.data.intake.MissionBoardSummary
import ai.antigem.data.intake.MissionFilter
import ai.antigem.data.intake.MissionItem
import ai.antigem.data.intake.OmegaBridge
import ai.antigem.data.intake.OmegaIntake
import ai.antigem.data.intake.OmegaMissionBoard
import ai.antigem.data.intake.OmegaPersistentContract
import ai.antigem.data.intake.OmegaPersistentService
import ai.antigem.data.intake.PersistentState
import ai.antigem.ui.onboarding.OmegaApexPackCard
import ai.antigem.ui.singularity.OmegaSingularityHub
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// DESIGN.md v1.0 OLED tokens
private val BgCanvas = Color(0xFF000000)
private val BgSurface1 = Color(0xFF0D1014)
private val BgSurface2 = Color(0xFF141920)
private val StrokeSubtle = Color(0xFF1F2630)
private val StrokeDock = Color(0xFF2A3441)
private val TextPrimary = Color(0xFFF4F7FA)
private val TextSecondary = Color(0xFF9AA7B8)
private val TextTertiary = Color(0xFF6E7B8C)
private val AccentCyan = Color(0xFF22D3EE)
private val Tier0Emerald = Color(0xFF10B981)
private val Tier1Amber = Color(0xFFF59E0B)
private val Tier2Crimson = Color(0xFFF43F5E)

private fun tierColor(tier: Int): Color = when {
    tier <= 0 -> Tier0Emerald
    tier == 1 -> Tier1Amber
    else -> Tier2Crimson
}

private fun statusColor(status: String): Color = when (status) {
    "delivered" -> Tier0Emerald
    "escalated", "rejected" -> Tier2Crimson
    "in_progress" -> AccentCyan
    "queued" -> Tier1Amber
    else -> TextSecondary
}

private val emptyBoard = MissionBoardSummary(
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

@Composable
fun MissionQueueScreen(
    isVisible: Boolean,
    onClose: () -> Unit,
    onOpenInChat: (String) -> Unit,
    autoStartVoice: Boolean = false,
    onVoiceHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var paths by remember { mutableStateOf(OmegaBridge.resolve(File(OmegaIntake.homePath(context)))) }

    var board by remember { mutableStateOf(emptyBoard) }
    var filter by remember { mutableStateOf(MissionFilter.ALL) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var draft by remember { mutableStateOf("") }
    var captureBusy by remember { mutableStateOf(false) }
    var captureError by remember { mutableStateOf<String?>(null) }
    var showApexPacks by remember { mutableStateOf(false) }
    var showSingularity by remember { mutableStateOf(false) }
    var persistentState by remember { mutableStateOf(PersistentState()) }
    var persistentBusy by remember { mutableStateOf(false) }
    var persistentMinutes by remember { mutableStateOf<Int?>(null) }
    var steerDraft by remember { mutableStateOf("") }

    suspend fun loadBoard() {
        val (freshPaths, parsed, persistentParsed) = withContext(Dispatchers.IO) {
            val resolved = OmegaBridge.resolve(File(OmegaIntake.homePath(context)))
            val missionsText = runCatching { resolved.queueFile.readText() }.getOrDefault("")
            val claimsText = runCatching { resolved.ledgerFile.readText() }.getOrDefault("")
            val persistentText = runCatching {
                val stateFile = OmegaPersistentContract.stateFile(resolved)
                if (stateFile.canRead()) stateFile.readText() else ""
            }.getOrDefault("")
            Triple(
                resolved,
                OmegaMissionBoard.parseBoard(missionsText, claimsText),
                OmegaPersistentContract.parseState(persistentText)
            )
        }
        paths = freshPaths
        board = parsed
        persistentState = persistentParsed
    }

    LaunchedEffect(isVisible) {
        if (isVisible) loadBoard()
    }

    LaunchedEffect(isVisible) {
        while (isVisible) {
            val fresh = withContext(Dispatchers.IO) {
                val resolved = OmegaBridge.resolve(File(OmegaIntake.homePath(context)))
                val stateFile = OmegaPersistentContract.stateFile(resolved)
                val text = runCatching { if (stateFile.canRead()) stateFile.readText() else "" }.getOrDefault("")
                OmegaPersistentContract.parseState(text)
            }
            persistentState = fresh
            delay(8_000)
        }
    }

    fun runPersistentControl(verb: String) {
        if (persistentBusy) return
        persistentBusy = true
        scope.launch {
            val command = when (verb) {
                "resume" -> OmegaPersistentContract.buildResumeCommand(paths)
                "stop" -> OmegaPersistentContract.buildStopCommand(paths)
                else -> OmegaPersistentContract.buildPauseCommand(paths)
            }
            val result = OmegaIntake.runKernelCommandSuspend(context, "omega-persistent-$verb", command)
            if (result.ok && verb == "stop") {
                OmegaPersistentService.stop(context)
            } else if (result.ok) {
                OmegaPersistentService.start(context)
            }
            persistentBusy = false
            loadBoard()
        }
    }

    fun cyclePersistentMinutes() {
        persistentMinutes = when (persistentMinutes) {
            null -> 60
            60 -> 240
            240 -> 720
            720 -> 1440
            else -> null
        }
    }

    fun runMissionAction(mission: MissionItem, approve: Boolean) {
        if (busyId != null) return
        busyId = mission.id
        errors = errors - mission.id
        scope.launch {
            val command = if (approve) {
                OmegaBridge.buildApproveTier1Command(paths, mission.id)
            } else {
                OmegaBridge.buildRejectCommand(paths, mission.id)
            }
            val result = OmegaIntake.runKernelCommandSuspend(
                context,
                if (approve) "omega-approve" else "omega-reject",
                command
            )
            busyId = null
            if (result.ok) {
                loadBoard()
            } else {
                errors = errors + (mission.id to result.detail)
            }
        }
    }

    fun submitDraft() {
        val goal = draft.trim()
        if (goal.isEmpty() || captureBusy) return
        captureBusy = true
        captureError = null
        scope.launch {
            val armedMinutes = persistentMinutes
            val result = if (armedMinutes != null) {
                val command = OmegaPersistentContract.buildStartCommand(paths, goal, armedMinutes)
                val persistentResult = OmegaIntake.runKernelCommandSuspend(context, "omega-persistent-start", command)
                if (persistentResult.ok) {
                    OmegaPersistentService.start(context)
                }
                persistentResult
            } else {
                val command = OmegaBridge.buildDecreeCommand(paths, goal, "app")
                OmegaIntake.runKernelCommandSuspend(context, "omega-decree", command)
            }
            captureBusy = false
            if (result.ok) {
                draft = ""
                loadBoard()
            } else {
                captureError = result.detail
            }
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
        if (spoken.isNotBlank() && !captureBusy) {
            draft = spoken
            captureBusy = true
            captureError = null
            scope.launch {
                val armedMinutes = persistentMinutes
                val result = if (armedMinutes != null) {
                    val command = OmegaPersistentContract.buildStartCommand(paths, spoken, armedMinutes)
                    val persistentResult = OmegaIntake.runKernelCommandSuspend(context, "omega-persistent-start", command)
                    if (persistentResult.ok) {
                        OmegaPersistentService.start(context)
                    }
                    persistentResult
                } else {
                    val command = OmegaBridge.buildDecreeCommand(paths, spoken, "voice")
                    OmegaIntake.runKernelCommandSuspend(context, "omega-decree", command)
                }
                captureBusy = false
                if (result.ok) {
                    draft = ""
                    loadBoard()
                } else {
                    captureError = result.detail
                }
            }
        }
    }

    fun launchVoiceCapture() {
        if (!captureBusy) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a mission…")
            }
            runCatching { speechLauncher.launch(intent) }
                .onFailure { captureError = "Voice recognizer unavailable" }
        }
    }

    LaunchedEffect(isVisible, autoStartVoice) {
        if (isVisible && autoStartVoice) {
            onVoiceHandled()
            launchVoiceCapture()
        }
    }

    val filtered = remember(board, filter) { OmegaMissionBoard.filterMissions(board, filter) }
    val activeTotal = (board.total - board.rejected).coerceAtLeast(0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgCanvas)
    ) {
        // Top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = "Mission Queue",
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(10.dp))
            val pillColor = if (paths.usingSharedBridge) Tier0Emerald else Tier1Amber
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50.dp))
                    .background(pillColor.copy(alpha = 0.12f))
                    .border(1.dp, pillColor, RoundedCornerShape(50.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (paths.usingSharedBridge) "SHARED VAULT" else "LOCAL HOME",
                    color = pillColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50.dp))
                    .background(BgSurface1)
                    .border(1.dp, AccentCyan, RoundedCornerShape(50.dp))
                    .clickable { showApexPacks = true }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Packs",
                    color = AccentCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50.dp))
                    .background(BgSurface1)
                    .border(1.dp, AccentCyan, RoundedCornerShape(50.dp))
                    .clickable {
                        scope.launch {
                            val cmd = OmegaBridge.buildDeadlineSyncCommand(paths)
                            OmegaIntake.runKernelCommandSuspend(context, "omega-deadlines", cmd)
                            loadBoard()
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Sync",
                    color = AccentCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50.dp))
                    .background(BgSurface1)
                    .border(1.dp, AccentCyan, RoundedCornerShape(50.dp))
                    .clickable { showSingularity = true }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "⚡ OS",
                    color = AccentCyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(onClick = { scope.launch { loadBoard() } }) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Refresh",
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (showSingularity) {
            OmegaSingularityHub(
                onClose = { showSingularity = false; scope.launch { loadBoard() } },
                onOpenInChat = { prompt -> showSingularity = false; onOpenInChat(prompt) },
                modifier = Modifier.weight(1f)
            )
        } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (persistentState.mode != "IDLE") {
                val persistentPillColor = when (persistentState.mode) {
                    "ACTIVE" -> AccentCyan
                    "SLEEPING" -> Color(0xFFA78BFA)
                    "PAUSED" -> Tier1Amber
                    "DONE" -> Tier0Emerald
                    "ESCALATED" -> Tier2Crimson
                    else -> TextSecondary
                }
                val persistentNowSec = System.currentTimeMillis() / 1000.0
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = BgSurface1,
                    border = BorderStroke(1.dp, persistentPillColor.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50.dp))
                                    .background(persistentPillColor.copy(alpha = 0.12f))
                                    .border(1.dp, persistentPillColor, RoundedCornerShape(50.dp))
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "∞ ${persistentState.mode}",
                                    color = persistentPillColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = OmegaPersistentContract.formatElapsedVsBudget(persistentState, persistentNowSec),
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = "Pass ${persistentState.passNum}/${persistentState.maxPasses}",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        if (persistentState.goal.isNotBlank()) {
                            Text(
                                text = persistentState.goal,
                                color = TextPrimary,
                                fontSize = 13.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val supervisorBadge = OmegaPersistentContract.supervisorBadgeText(persistentState)
                        val treeSummary = OmegaPersistentContract.treeSummaryText(persistentState)
                        if (supervisorBadge.isNotBlank() || treeSummary.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (supervisorBadge.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50.dp))
                                            .background(AccentCyan.copy(alpha = 0.12f))
                                            .border(1.dp, AccentCyan, RoundedCornerShape(50.dp))
                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = supervisorBadge,
                                            color = AccentCyan,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                if (treeSummary.isNotBlank()) {
                                    if (supervisorBadge.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = treeSummary,
                                        color = TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                        if (persistentState.lastDiagnosis.isNotBlank()) {
                            Text(
                                text = persistentState.lastDiagnosis,
                                color = TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (persistentState.mode == "ESCALATED" && persistentState.lastError.isNotBlank()) {
                            Text(
                                text = persistentState.lastError,
                                color = Tier2Crimson,
                                fontSize = 12.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (persistentState.mode == "ACTIVE" || persistentState.mode == "SLEEPING" || persistentState.mode == "PAUSED") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (persistentState.mode == "PAUSED") {
                                    Button(
                                        onClick = { runPersistentControl("resume") },
                                        enabled = !persistentBusy,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = AccentCyan,
                                            contentColor = Color.Black
                                        ),
                                        modifier = Modifier.weight(1f).height(40.dp)
                                    ) {
                                        Text(text = "Resume", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                } else {
                                    Button(
                                        onClick = { runPersistentControl("pause") },
                                        enabled = !persistentBusy,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = AccentCyan,
                                            contentColor = Color.Black
                                        ),
                                        modifier = Modifier.weight(1f).height(40.dp)
                                    ) {
                                        Text(text = "Pause", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { runPersistentControl("stop") },
                                    enabled = !persistentBusy,
                                    border = BorderStroke(1.dp, Tier2Crimson),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = BgSurface2,
                                        contentColor = Tier2Crimson
                                    ),
                                    modifier = Modifier.weight(1f).height(40.dp)
                                ) {
                                    Text(text = "Stop", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(50.dp))
                                        .background(BgSurface2)
                                        .border(1.dp, StrokeSubtle, RoundedCornerShape(50.dp))
                                        .padding(horizontal = 14.dp, vertical = 2.dp)
                                ) {
                                    BasicTextField(
                                        value = steerDraft,
                                        onValueChange = { steerDraft = it },
                                        enabled = !persistentBusy,
                                        textStyle = TextStyle(color = TextPrimary, fontSize = 13.sp),
                                        cursorBrush = SolidColor(AccentCyan),
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        decorationBox = { innerTextField ->
                                            Box(contentAlignment = Alignment.CenterStart) {
                                                if (steerDraft.isEmpty()) {
                                                    Text(
                                                        text = "Steer mid-run (wakes sleep)…",
                                                        color = TextTertiary,
                                                        fontSize = 13.sp
                                                    )
                                                }
                                                innerTextField()
                                            }
                                        }
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (steerDraft.isNotBlank() && !persistentBusy) {
                                            scope.launch {
                                                persistentBusy = true
                                                OmegaIntake.runKernelCommandSuspend(context, "omega-persistent-steer", OmegaPersistentContract.buildSteerCommand(paths, steerDraft))
                                                steerDraft = ""
                                                persistentBusy = false
                                                loadBoard()
                                            }
                                        }
                                    },
                                    enabled = !persistentBusy,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AccentCyan,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Text(text = "Steer", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (steerDraft.isNotBlank() && !persistentBusy) {
                                            scope.launch {
                                                persistentBusy = true
                                                OmegaIntake.runKernelCommandSuspend(context, "omega-persistent-followup", OmegaPersistentContract.buildFollowUpCommand(paths, steerDraft))
                                                steerDraft = ""
                                                persistentBusy = false
                                                loadBoard()
                                            }
                                        }
                                    },
                                    enabled = !persistentBusy,
                                    border = BorderStroke(1.dp, AccentCyan),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = BgSurface2,
                                        contentColor = AccentCyan
                                    ),
                                    modifier = Modifier.height(40.dp)
                                ) {
                                    Text(text = "+Next", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (persistentState.pendingSteers > 0 || persistentState.pendingFollowups > 0) {
                                Text(
                                    text = "Pending steers: ${persistentState.pendingSteers} · Follow-ups: ${persistentState.pendingFollowups}",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }

            // Completion card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = BgSurface1,
                border = BorderStroke(1.dp, StrokeSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${board.completionPct}%",
                            color = AccentCyan,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "${board.delivered} / $activeTotal delivered",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        if (board.overdueCount > 0) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50.dp))
                                    .background(Tier2Crimson.copy(alpha = 0.12f))
                                    .border(1.dp, Tier2Crimson, RoundedCornerShape(50.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "${board.overdueCount} OVERDUE",
                                    color = Tier2Crimson,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    val fraction = (board.completionPct / 100f).coerceIn(0f, 1f)
                    val fillColor = if (board.completionPct >= 100) Tier0Emerald else AccentCyan
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50.dp))
                            .background(BgSurface2)
                    ) {
                        if (fraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50.dp))
                                    .background(fillColor)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatBadge(
                            label = "Tap",
                            value = board.queuedTier1 + board.queuedTier2,
                            color = Tier1Amber,
                            modifier = Modifier.weight(1f)
                        )
                        StatBadge(
                            label = "Active",
                            value = board.queuedTier0 + board.inProgress,
                            color = AccentCyan,
                            modifier = Modifier.weight(1f)
                        )
                        StatBadge(
                            label = "Done",
                            value = board.delivered,
                            color = Tier0Emerald,
                            icon = Icons.Outlined.CheckCircle,
                            modifier = Modifier.weight(1f)
                        )
                        StatBadge(
                            label = "Escalated",
                            value = board.escalated,
                            color = Tier2Crimson,
                            icon = Icons.Outlined.WarningAmber,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Live background activity watchdog (real-time terminal tail + 1-tap Watch Live)
            OmegaLiveActivityBox(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)
            )

            // Filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val chips = listOf(
                    MissionFilter.ALL to "All",
                    MissionFilter.NEEDS_TAP to "Needs Tap",
                    MissionFilter.ACTIVE to "Active",
                    MissionFilter.DELIVERED to "Delivered",
                    MissionFilter.FAILED to "Failed"
                )
                chips.forEach { (chipFilter, label) ->
                    val selected = filter == chipFilter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50.dp))
                            .background(if (selected) BgSurface2 else BgSurface1)
                            .border(1.dp, if (selected) AccentCyan else StrokeSubtle, RoundedCornerShape(50.dp))
                            .clickable { filter = chipFilter }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (selected) TextPrimary else TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }

            // Mission list
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 12.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 64.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Tier0Emerald)
                            )
                            Text(
                                text = if (board.missions.isEmpty()) "Queue clear. Kernel idle." else "No missions in this filter",
                                color = TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = paths.queueFile.absolutePath,
                                color = TextTertiary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                items(
                    items = filtered,
                    key = { mission -> mission.id.ifBlank { "row-${mission.goal.hashCode()}" } }
                ) { mission ->
                    MissionCard(
                        mission = mission,
                        claimsById = board.claimsById,
                        busy = busyId == mission.id,
                        error = errors[mission.id],
                        onApprove = { runMissionAction(mission, approve = true) },
                        onReject = { runMissionAction(mission, approve = false) },
                        onReviewInChat = {
                            onOpenInChat("Review Tier-${mission.tier} mission [${mission.id}]: ${mission.goal}")
                        }
                    )
                }
            }
        }
        }

        if (!showSingularity) {
        // Quick capture bar (thumb zone)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgSurface1)
                .navigationBarsPadding()
                .imePadding()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(StrokeDock)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50.dp))
                        .background(BgSurface2)
                        .border(1.dp, StrokeSubtle, RoundedCornerShape(50.dp))
                        .padding(horizontal = 16.dp, vertical = 2.dp)
                ) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        enabled = !captureBusy,
                        textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
                        cursorBrush = SolidColor(AccentCyan),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitDraft() }),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (draft.isEmpty()) {
                                    Text(
                                        text = "Add a mission to the queue…",
                                        color = TextTertiary,
                                        fontSize = 15.sp
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                }
                if (draft.isNotEmpty() && !captureBusy) {
                    IconButton(onClick = { draft = "" }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear",
                            tint = TextTertiary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(if (persistentMinutes != null) AccentCyan.copy(alpha = 0.18f) else BgSurface2)
                        .border(1.dp, if (persistentMinutes != null) AccentCyan else StrokeSubtle, RoundedCornerShape(50.dp))
                        .clickable { cyclePersistentMinutes() }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = persistentMinutes?.let { "∞ ${OmegaPersistentContract.formatDurationShort(it)}" } ?: "∞",
                        color = if (persistentMinutes != null) AccentCyan else TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(BgSurface2)
                        .border(1.dp, AccentCyan, CircleShape)
                        .clickable { launchVoiceCapture() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Mic,
                        contentDescription = "Voice capture",
                        tint = AccentCyan,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (draft.isBlank() || captureBusy) BgSurface2 else AccentCyan)
                        .clickable(enabled = draft.isNotBlank() && !captureBusy) { submitDraft() },
                    contentAlignment = Alignment.Center
                ) {
                    if (captureBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = AccentCyan,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = "Add mission",
                            tint = if (draft.isBlank()) TextTertiary else Color.Black,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            if (captureError != null) {
                Text(
                    text = captureError ?: "",
                    color = Tier2Crimson,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                )
            }
        }
        }
    }

    if (showApexPacks) {
        AlertDialog(
            onDismissRequest = { showApexPacks = false },
            containerColor = BgSurface1,
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    OmegaApexPackCard()
                }
            },
            confirmButton = {
                TextButton(onClick = { showApexPacks = false }) {
                    Text(
                        text = "Close",
                        color = AccentCyan,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        )
    }
}

@Composable
private fun StatBadge(
    label: String,
    value: Int,
    color: Color,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(BgSurface2)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = value.toString(),
                color = color,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = label,
            color = TextTertiary,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun MissionCard(
    mission: MissionItem,
    claimsById: Map<String, ClaimReceipt>,
    busy: Boolean,
    error: String?,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onReviewInChat: () -> Unit
) {
    var expanded by remember(mission.id) { mutableStateOf(false) }
    val receipts = mission.evidenceIds.mapNotNull { claimsById[it] }
    val firstHash = receipts.firstOrNull()?.outputHash ?: mission.evidenceIds.firstOrNull() ?: ""
    val tierBadgeColor = tierColor(mission.tier)
    val statusPillColor = statusColor(mission.status)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BgSurface1,
        border = BorderStroke(1.dp, StrokeSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(tierBadgeColor.copy(alpha = 0.15f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "T${mission.tier}",
                        color = tierBadgeColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(statusPillColor.copy(alpha = 0.12f))
                        .border(1.dp, statusPillColor.copy(alpha = 0.5f), RoundedCornerShape(50.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = mission.status.uppercase(),
                        color = statusPillColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(BgSurface2)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = mission.domain,
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (mission.id.isNotBlank()) {
                    Text(
                        text = mission.id.take(10),
                        color = TextTertiary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Text(
                text = mission.goal,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            if (mission.deadline != null) {
                val deadlineText = mission.deadline ?: ""
                val days = mission.daysUntilDeadline
                val isTerminal = mission.status == "delivered" || mission.status == "rejected"
                if (!isTerminal && days != null && days < 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50.dp))
                            .background(Tier2Crimson.copy(alpha = 0.12f))
                            .border(1.dp, Tier2Crimson, RoundedCornerShape(50.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "OVERDUE ${-(days ?: 0)}d · $deadlineText",
                            color = Tier2Crimson,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else if (!isTerminal && days == 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50.dp))
                            .background(Tier1Amber.copy(alpha = 0.12f))
                            .border(1.dp, Tier1Amber, RoundedCornerShape(50.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "DUE TODAY · $deadlineText",
                            color = Tier1Amber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else if (!isTerminal && days != null && days in 1..3) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50.dp))
                            .background(Tier1Amber.copy(alpha = 0.12f))
                            .border(1.dp, Tier1Amber, RoundedCornerShape(50.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "DUE IN ${days ?: 0}d · $deadlineText",
                            color = Tier1Amber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Text(
                        text = "Due $deadlineText",
                        color = TextTertiary,
                        fontSize = 12.sp
                    )
                }
            }

            if ((mission.status == "escalated" || mission.status == "rejected") && mission.notes.isNotEmpty()) {
                Text(
                    text = mission.notes.last(),
                    color = TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (mission.evidenceIds.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(Tier0Emerald.copy(alpha = 0.12f))
                        .border(1.dp, Tier0Emerald.copy(alpha = 0.5f), RoundedCornerShape(50.dp))
                        .clickable { expanded = !expanded }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = Tier0Emerald,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (mission.evidenceIds.size == 1) "1 receipt" else "${mission.evidenceIds.size} receipts",
                        color = Tier0Emerald,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (firstHash.isNotBlank()) {
                        Text(
                            text = firstHash.take(12),
                            color = Tier0Emerald.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Hide receipts" else "Show receipts",
                        tint = Tier0Emerald,
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (expanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(BgSurface2)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (receipts.isEmpty()) {
                            Text(
                                text = "Receipts not yet in the ledger.",
                                color = TextTertiary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        } else {
                            receipts.forEach { receipt ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    if (receipt.claim.isNotBlank()) {
                                        Text(
                                            text = receipt.claim,
                                            color = TextPrimary,
                                            fontSize = 12.sp
                                        )
                                    }
                                    if (receipt.command.isNotBlank()) {
                                        Text(
                                            text = receipt.command,
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "exit ${receipt.exitCode?.toString() ?: "?"} · ${receipt.outputHash.take(12)} · ${receipt.ts}",
                                        color = TextTertiary,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            }

            when {
                mission.status == "queued" && mission.tier == 1 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onApprove,
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentCyan,
                                contentColor = Color.Black
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Text(
                                text = "Approve",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = onReject,
                            enabled = !busy,
                            border = BorderStroke(1.dp, Tier2Crimson),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = BgSurface2,
                                contentColor = Tier2Crimson
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Text(
                                text = "Reject",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = AccentCyan,
                                strokeWidth = 2.dp
                            )
                        }
                    }
                }
                (mission.status == "queued" && mission.tier >= 2) || mission.status == "escalated" -> {
                    OutlinedButton(
                        onClick = onReviewInChat,
                        border = BorderStroke(1.dp, Tier2Crimson),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = BgSurface2,
                            contentColor = Tier2Crimson
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text(
                            text = "Review in Chat",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (error != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Tier2Crimson.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = Tier2Crimson,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = error,
                        color = Tier2Crimson,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}
