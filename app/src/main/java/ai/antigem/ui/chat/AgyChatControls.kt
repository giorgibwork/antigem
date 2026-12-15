package ai.antigem.ui.chat

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.IconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.intake.OmegaBridge
import ai.antigem.data.intake.OmegaIntake
import ai.antigem.data.intake.OmegaPersistentContract
import ai.antigem.data.intake.OmegaPersistentService
import ai.antigem.data.intake.PersistentState
import ai.antigem.data.remote.AgyHubClient
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.AiModel
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.theme.QuotaGreen
import ai.antigem.ui.claude.ClaudePickerSheet
import ai.antigem.ui.claude.ControlChip
import ai.antigem.ui.claude.PickerOption
import ai.antigem.ui.claude.UsageBar
import ai.antigem.ui.claude.usageColor
import ai.antigem.ui.components.AgyAccent
import exa.language_server_pb.ContextWindowUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Antigravity's command permission presets, as Settings → Commands & Permissions sets them. */
private enum class AgyPreset { DEFAULT, FULL_MACHINE, TURBO, CUSTOM }

private fun presetOf(s: AgyHubClient.GlobalUserSettings): AgyPreset {
    val exec = s.autoExecutionPolicy
    val files = s.nonWorkspaceFileAccessPolicy
    return when {
        exec.contains("OFF", ignoreCase = true) && files.contains("ASK", ignoreCase = true) -> AgyPreset.DEFAULT
        exec.contains("OFF", ignoreCase = true) && files.contains("ALLOW", ignoreCase = true) -> AgyPreset.FULL_MACHINE
        exec.contains("EAGER", ignoreCase = true) && files.contains("ALLOW", ignoreCase = true) -> AgyPreset.TURBO
        else -> AgyPreset.CUSTOM
    }
}

private fun presetLabel(p: AgyPreset): String = when (p) {
    AgyPreset.DEFAULT -> L.common.default
    AgyPreset.FULL_MACHINE -> L.chat.agyChatControls.fullMachine
    AgyPreset.TURBO -> L.chat.agyChatControls.turbo
    AgyPreset.CUSTOM -> L.settings.dialog.custom
}

private fun presetDescription(p: AgyPreset): String = when (p) {
    AgyPreset.DEFAULT -> L.settings.dialog.terminalCommandsRequireConfirmationFiles
    AgyPreset.FULL_MACHINE -> L.settings.dialog.terminalCommandsRequireConfirmationFull
    AgyPreset.TURBO -> L.settings.dialog.fullAutoRunTerminalCommandsExecute
    AgyPreset.CUSTOM -> L.settings.dialog.configureTerminalCommandExecutionAnd
}

private fun presetIcon(p: AgyPreset): ImageVector = when (p) {
    AgyPreset.DEFAULT -> Icons.Outlined.Shield
    AgyPreset.FULL_MACHINE -> Icons.Outlined.FolderOpen
    AgyPreset.TURBO -> Icons.Outlined.Bolt
    AgyPreset.CUSTOM -> Icons.Outlined.Tune
}

// the colours of the presets' badges in Settings
private fun presetColor(p: AgyPreset): Color = when (p) {
    AgyPreset.DEFAULT -> AppColors.accentTeal
    AgyPreset.FULL_MACHINE -> AppColors.warning
    AgyPreset.TURBO -> QuotaGreen
    AgyPreset.CUSTOM -> AppColors.accentAlt
}

/** (auto-execution policy, file access policy) of a preset, the values Settings writes. */
private fun presetValues(p: AgyPreset): Pair<String, String>? = when (p) {
    AgyPreset.DEFAULT -> "CASCADE_COMMANDS_AUTO_EXECUTION_OFF" to "AGENT_SETTING_POLICY_ASK"
    AgyPreset.FULL_MACHINE -> "CASCADE_COMMANDS_AUTO_EXECUTION_OFF" to "AGENT_SETTING_POLICY_ALLOW"
    AgyPreset.TURBO -> "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER" to "AGENT_SETTING_POLICY_ALLOW"
    AgyPreset.CUSTOM -> null
}

// thinking levels low to high; one the app doesn't know goes last
private fun levelRank(m: AiModel): Int = when (m.levelKey.lowercase()) {
    "minimal" -> 0
    "low" -> 1
    "medium", "med" -> 2
    "high" -> 3
    "xhigh" -> 4
    "max" -> 5
    else -> 6
}

private fun tokens(n: Int): String = when {
    n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1000 -> "${n / 1000}k"
    else -> n.toString()
}

/**
 * Antigravity chat controls above the input, like Claude Code's strip: the command permission preset, the model's
 * thinking level and the context window. Each chip shows what the hub reported, and one it has not reported yet is
 * left out: the preset once the hub's settings are read, the level only for a model the hub groups by level (Gemini 4
 * Hydrogen: Low … Extra High), the context once the chat has a reading.
 *
 * [isCloud]: a cloud chat runs in Google's cloud, where the hub's command presets don't apply (no preset chip).
 * [hubOnline]: the hub answers; the presets are read once it does.
 * [onCompact]: sends `/compact` (null when the hub has no such command or the chat is busy).
 */
@Composable
fun AgyControlsStrip(
    viewModel: ChatViewModel,
    isCloud: Boolean,
    hubOnline: Boolean,
    onOpenPermissionSettings: () -> Unit,
    onCompact: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val security by viewModel.globalSecuritySettings.collectAsState()
    val projects by viewModel.projectsList.collectAsState()
    val models by viewModel.enabledModels.collectAsState()
    val selectedId by viewModel.selectedModelId.collectAsState()
    val context by viewModel.agyBackend.contextUsage.collectAsState()
    // the presets are the hub's settings: read here once the hub answers (the Settings page reads them again when it
    // opens). A hub that just started can miss the first read, so it is tried a few times.
    LaunchedEffect(hubOnline) {
        if (!hubOnline) return@LaunchedEffect
        repeat(3) {
            if (viewModel.globalSecuritySettings.value != null) return@LaunchedEffect
            viewModel.loadSecurityAndProjectSettings()
            kotlinx.coroutines.delay(10_000)
        }
    }
    var presetSheet by remember { mutableStateOf(false) }
    var levelSheet by remember { mutableStateOf(false) }
    var contextDialog by remember { mutableStateOf(false) }
    var browserDialog by remember { mutableStateOf(false) }
    val androidContext = LocalContext.current
    val persistentScope = rememberCoroutineScope()
    var persistentState by remember { mutableStateOf(PersistentState()) }
    var persistentDialog by remember { mutableStateOf(false) }
    var armedMinutes by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            persistentState = loadPersistentState(androidContext)
            delay(8_000)
        }
    }
    // 1s tick for the Codex-style progress row above the composer (elapsed shown compact, like Codex).
    var persistentNowSec by remember { mutableStateOf(System.currentTimeMillis() / 1000.0) }
    LaunchedEffect(persistentState.active) {
        if (persistentState.active) {
            while (true) {
                persistentNowSec = System.currentTimeMillis() / 1000.0
                delay(1000)
            }
        }
    }

    val model = models.firstOrNull { it.id == selectedId }
    val levels = remember(models, model?.groupKey) {
        model?.groupKey?.takeIf { it.isNotBlank() }?.let { g -> models.filter { it.groupKey == g }.sortedBy(::levelRank) }.orEmpty()
    }
    val preset = if (isCloud) null else security?.let(::presetOf)
    val usage = context?.usage?.takeIf { it.max_context_tokens > 0 }
    // the chosen model's own limit: switching models changes it at once (the hub's reading follows with the next reply)
    val maxTokens = model?.contextLimit?.takeIf { it > 0 } ?: usage?.max_context_tokens ?: 0
    // an agy older than AntiGem needs: asks to update it (Settings → Account & CLI), before the strip may leave early
    ai.antigem.ui.agents.AgyUpdateDialog(hubOnline) { viewModel.requestSettingsSection("AGY_CLI") }
    // Browser chip: agy's own web page for local chats (a cloud chat runs in Google's cloud)
    val browserChip = !isCloud
    // Persistent chip: the local OMEGA kernel loop (also local-only, like the browser chip)
    val persistentChip = !isCloud
    if (preset == null && (model == null || levels.size < 2) && usage == null && !browserChip && !persistentChip && !PromptNav.available) return

    // Codex-style goal progress row (above the composer): spinner + shimmer label + compact elapsed + pause/edit/clear.
    if (persistentState.active) {
        val goalTransition = rememberInfiniteTransition(label = "goalrow")
        var goalSpinnerMs by remember { mutableStateOf(0L) }
        LaunchedEffect(persistentState.active) {
            if (persistentState.active) {
                val start = System.currentTimeMillis()
                while (true) {
                    goalSpinnerMs = System.currentTimeMillis() - start
                    delay(CodexMotion.FRAME_MS)
                }
            }
        }
        var goalShimmerMs by remember { mutableStateOf(0L) }
        LaunchedEffect(persistentState.active) {
            if (persistentState.active) {
                val start = System.currentTimeMillis()
                while (true) {
                    goalShimmerMs = System.currentTimeMillis() - start
                    delay(CodexMotion.FRAME_MS)
                }
            }
        }
        val goalAccent = when (persistentState.mode) {
            "ACTIVE" -> Color(0xFF22D3EE)
            "SLEEPING" -> Color(0xFFA78BFA)
            "PAUSED" -> Color(0xFFF59E0B)
            "ESCALATED" -> Color(0xFFF43F5E)
            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
        }
        fun persistentCommand(tag: String, command: String, restartService: Boolean) {
            persistentScope.launch {
                val pathsNow = OmegaBridge.resolve(File(OmegaIntake.homePath(androidContext)))
                OmegaIntake.runKernelCommandSuspend(androidContext, tag, command)
                if (restartService) OmegaPersistentService.start(androidContext) else OmegaPersistentService.stop(androidContext)
                persistentState = loadPersistentState(androidContext)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = CodexMotion.spinnerFrame(goalSpinnerMs),
                fontSize = 16.sp, fontWeight = FontWeight.Bold, color = goalAccent,
                modifier = Modifier.width(18.dp)
            )
            val goalLabel = when (persistentState.mode) {
                "ACTIVE" -> "Working toward goal"
                "SLEEPING" -> "Goal sleeping"
                "PAUSED" -> "Goal paused"
                "ESCALATED" -> "Goal escalated"
                else -> "Goal"
            }
            if (persistentState.mode == "ACTIVE") {
                val glyphCenters = remember(goalLabel) {
                    var column = 0.0
                    goalLabel.map { ch ->
                        val c = column + 0.5
                        column += if (ch.code > 0x2E80) 2.0 else 1.0
                        c
                    }
                }
                val widthCols = glyphCenters.size.toDouble().coerceAtLeast(1.0)
                Row {
                    goalLabel.forEachIndexed { i, ch ->
                        val a = CodexMotion.glyphAlpha(glyphCenters[i], widthCols, goalShimmerMs)
                        Text(
                            text = ch.toString(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = goalAccent.copy(alpha = (0.25 + 0.75 * a).toFloat())
                        )
                    }
                }
            } else {
                Text(goalLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = goalAccent)
            }
            Text(
                text = "(${OmegaPersistentContract.formatElapsedCompact(persistentState, persistentNowSec)})",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
            )
            if (persistentState.goal.isNotBlank()) {
                Text(
                    text = persistentState.goal, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f)
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            IconButton(
                onClick = {
                    if (persistentState.mode == "PAUSED") {
                        persistentCommand("omega-persistent-resume", OmegaPersistentContract.buildResumeCommand(OmegaBridge.resolve(File(OmegaIntake.homePath(androidContext)))), true)
                    } else {
                        persistentCommand("omega-persistent-pause", OmegaPersistentContract.buildPauseCommand(OmegaBridge.resolve(File(OmegaIntake.homePath(androidContext)))), true)
                    }
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    if (persistentState.mode == "PAUSED") Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                    contentDescription = null, tint = goalAccent, modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = { persistentDialog = true }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Outlined.Edit, contentDescription = null, tint = goalAccent, modifier = Modifier.size(17.dp))
            }
            IconButton(
                onClick = {
                    persistentCommand("omega-persistent-stop", OmegaPersistentContract.buildStopCommand(OmegaBridge.resolve(File(OmegaIntake.homePath(androidContext)))), false)
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Outlined.Close, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.size(17.dp))
            }
        }
    }
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        preset?.let { p ->
            ControlChip(
                text = presetLabel(p),
                icon = presetIcon(p),
                color = presetColor(p),
                highlighted = p != AgyPreset.DEFAULT,
                onClick = { presetSheet = true }
            )
        }
        if (model != null && levels.size > 1) {
            ControlChip(
                text = L.chat.agyChatControls.thinkingLevel(model.tier?.ifBlank { null } ?: model.levelKey),
                icon = Icons.Outlined.Psychology,
                color = AgyAccent,
                highlighted = true,
                onClick = { levelSheet = true }
            )
        }
        if (persistentChip) {
            val persistentColor = when {
                persistentState.active && persistentState.mode == "ACTIVE" -> Color(0xFF22D3EE)
                persistentState.active && persistentState.mode == "SLEEPING" -> Color(0xFFA78BFA)
                persistentState.active && persistentState.mode == "PAUSED" -> Color(0xFFF59E0B)
                else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            }
            ControlChip(
                text = OmegaPersistentContract.chipLabel(persistentState, armedMinutes),
                icon = Icons.Outlined.AllInclusive,
                color = persistentColor,
                highlighted = persistentState.active,
                onClick = { persistentDialog = true }
            )
        }
        usage?.let { u ->
            val fraction = u.estimated_tokens_used.toDouble() / maxTokens
            ControlChip(
                text = L.chat.agyChatControls.contextPercent((fraction * 100).toInt()),
                icon = Icons.Outlined.DataUsage,
                color = usageColor(fraction),
                onClick = { contextDialog = true }
            )
        }
        if (browserChip) {
            ControlChip(
                text = L.chat.agyChatControls.browser,
                icon = Icons.Outlined.Language,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                onClick = { browserDialog = true }
            )
        }
        PromptsChip()
    }

    if (presetSheet) {
        val current = preset ?: AgyPreset.DEFAULT
        ClaudePickerSheet(L.settings.dialog.commandsPermissions, L.chat.agyChatControls.commandsAndFilesOutsideTheProject, { presetSheet = false }, agent = AgentKind.AGY) {
            listOf(AgyPreset.DEFAULT, AgyPreset.FULL_MACHINE, AgyPreset.TURBO, AgyPreset.CUSTOM).forEach { p ->
                PickerOption(
                    title = presetLabel(p),
                    description = presetDescription(p),
                    color = presetColor(p),
                    selected = p == current,
                    icon = presetIcon(p),
                    onClick = {
                        presetSheet = false
                        val values = presetValues(p)
                        if (values != null) viewModel.updateGlobalSecurityPreset(values.first, values.second) else onOpenPermissionSettings()
                    }
                )
            }
            // the presets are the hub's own settings: every Antigravity chat follows them, a project with its own wins
            val note = if (projects.any { !it.isInheritingGlobal }) L.chat.agyChatControls.forEveryAntigravityChatProjectsWith else L.chat.agyChatControls.forEveryAntigravityChat
            Row(Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f), modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text(note, fontSize = 11.5.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
            }
        }
    }

    if (levelSheet && model != null) {
        ClaudePickerSheet(L.common.thinking, L.chat.agyChatControls.howLongBasenameThinks(model.baseName.ifBlank { model.displayName }), { levelSheet = false }, agent = AgentKind.AGY) {
            levels.forEachIndexed { index, m ->
                PickerOption(
                    title = m.tier?.ifBlank { null } ?: m.levelKey,
                    description = m.description.ifBlank { m.displayName },
                    color = AgyAccent,
                    selected = m.id == selectedId,
                    leading = { LevelBars(index + 1, levels.size, AgyAccent) },
                    onClick = {
                        levelSheet = false
                        viewModel.selectModel(m.id)
                    }
                )
            }
        }
    }

    if (contextDialog) AgyContextDialog(usage, maxTokens, onCompact) { contextDialog = false }

    if (browserDialog) {
        // a chat the hub knows (one with messages) opens at /c/<id>; a new one at the web page's home
        val cascadeId = viewModel.currentConversation.value?.id?.takeIf { viewModel.messages.value.isNotEmpty() }
        AgyBrowserDialog(cascadeId) { browserDialog = false }
    }

    if (persistentDialog) {
        OmegaPersistentDialog(
            state = persistentState,
            onDismiss = { persistentDialog = false },
            onStart = { goal, minutes ->
                persistentScope.launch {
                    val pathsNow = OmegaBridge.resolve(File(OmegaIntake.homePath(androidContext)))
                    OmegaIntake.runKernelCommandSuspend(
                        androidContext,
                        "omega-persistent-start",
                        OmegaPersistentContract.buildStartCommand(pathsNow, goal, minutes)
                    )
                    OmegaPersistentService.start(androidContext)
                    armedMinutes = null
                    persistentState = loadPersistentState(androidContext)
                }
            },
            onPause = {
                persistentScope.launch {
                    val pathsNow = OmegaBridge.resolve(File(OmegaIntake.homePath(androidContext)))
                    OmegaIntake.runKernelCommandSuspend(
                        androidContext,
                        "omega-persistent-pause",
                        OmegaPersistentContract.buildPauseCommand(pathsNow)
                    )
                    OmegaPersistentService.start(androidContext)
                    persistentState = loadPersistentState(androidContext)
                }
            },
            onResume = {
                persistentScope.launch {
                    val pathsNow = OmegaBridge.resolve(File(OmegaIntake.homePath(androidContext)))
                    OmegaIntake.runKernelCommandSuspend(
                        androidContext,
                        "omega-persistent-resume",
                        OmegaPersistentContract.buildResumeCommand(pathsNow)
                    )
                    OmegaPersistentService.start(androidContext)
                    persistentState = loadPersistentState(androidContext)
                }
            },
            onStop = {
                persistentScope.launch {
                    val pathsNow = OmegaBridge.resolve(File(OmegaIntake.homePath(androidContext)))
                    OmegaIntake.runKernelCommandSuspend(
                        androidContext,
                        "omega-persistent-stop",
                        OmegaPersistentContract.buildStopCommand(pathsNow)
                    )
                    OmegaPersistentService.stop(androidContext)
                    persistentState = loadPersistentState(androidContext)
                }
            },
            onSteer = { message ->
                persistentScope.launch {
                    val pathsNow = OmegaBridge.resolve(File(OmegaIntake.homePath(androidContext)))
                    OmegaIntake.runKernelCommandSuspend(
                        androidContext,
                        "omega-persistent-steer",
                        OmegaPersistentContract.buildSteerCommand(pathsNow, message)
                    )
                    OmegaPersistentService.start(androidContext)
                    persistentState = loadPersistentState(androidContext)
                }
            },
            onFollowUp = { goal ->
                persistentScope.launch {
                    val pathsNow = OmegaBridge.resolve(File(OmegaIntake.homePath(androidContext)))
                    OmegaIntake.runKernelCommandSuspend(
                        androidContext,
                        "omega-persistent-followup",
                        OmegaPersistentContract.buildFollowUpCommand(pathsNow, goal)
                    )
                    OmegaPersistentService.start(androidContext)
                    persistentState = loadPersistentState(androidContext)
                }
            },
            onOpenMissions = {
                persistentDialog = false
                viewModel.requestViewMode("MISSIONS")
            }
        )
    }
}

private suspend fun loadPersistentState(context: Context): PersistentState {
    val paths = OmegaBridge.resolve(File(OmegaIntake.homePath(context)))
    val file = OmegaPersistentContract.stateFile(paths)
    return withContext(Dispatchers.IO) {
        val text = runCatching { if (file.canRead()) file.readText() else "" }.getOrDefault("")
        OmegaPersistentContract.parseState(text)
    }
}

/** OMEGA Persistent Mode ∞ sheet: animated orb ring, live ticking progress, pass dots, steer controls.
 *  OpenAI-style bottom sheet: slides up, drag to dismiss, everything animates from the live state file. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OmegaPersistentDialog(
    state: PersistentState,
    onDismiss: () -> Unit,
    onStart: (goal: String, minutes: Int) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onSteer: (String) -> Unit = {},
    onFollowUp: (String) -> Unit = {},
    onOpenMissions: () -> Unit
) {
    var goalText by remember { mutableStateOf("") }
    var steerText by remember { mutableStateOf("") }
    var selectedMinutes by remember { mutableStateOf(240) }
    val active = state.active || state.mode != "IDLE"
    val paused = state.mode == "PAUSED"
    // Live clock: the old sheet froze the timer at open time; tick every second while a mission is on.
    var nowSec by remember { mutableStateOf(System.currentTimeMillis() / 1000.0) }
    LaunchedEffect(active) {
        if (active) {
            while (true) {
                nowSec = System.currentTimeMillis() / 1000.0
                delay(1000)
            }
        }
    }
    val elapsedSec = if (state.startedTs > 0.0) (nowSec - state.startedTs).coerceAtLeast(0.0) else 0.0
    val budgetSec = state.budgetMinutes.coerceAtLeast(1) * 60.0
    val fraction = (elapsedSec / budgetSec).toFloat().coerceIn(0f, 1f)
    val overSec = (elapsedSec - budgetSec).toInt()
    val accent = when (state.mode) {
        "ACTIVE" -> Color(0xFF22D3EE)
        "SLEEPING" -> Color(0xFF818CF8)
        "PAUSED" -> Color(0xFFF59E0B)
        "ESCALATED" -> Color(0xFFF43F5E)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    }
    val animFraction by animateFloatAsState(fraction, tween(700), label = "progress")
    val transition = rememberInfiniteTransition(label = "orb")
    val sweep by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.55f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "pulse"
    )
    var shimmerMs by remember { mutableStateOf(0L) }
    LaunchedEffect(active) {
        if (active) {
            val start = System.currentTimeMillis()
            while (true) {
                shimmerMs = System.currentTimeMillis() - start
                delay(CodexMotion.FRAME_MS)
            }
        }
    }
    val spinning = state.mode == "ACTIVE"
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = ai.antigem.ui.components.rememberSheetStateFullUnderTalkBack(),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: animated orb ring (progress arc + rotating sweep) beside title and status pill.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 5.dp.toPx()
                        val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
                        val topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2)
                        drawArc(
                            color = accent.copy(alpha = 0.18f), startAngle = -90f, sweepAngle = 360f,
                            useCenter = false, topLeft = topLeft, size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = accent, startAngle = -90f, sweepAngle = 360f * animFraction,
                            useCenter = false, topLeft = topLeft, size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                        if (spinning) {
                            drawArc(
                                color = accent.copy(alpha = 0.55f * pulse), startAngle = sweep - 70f, sweepAngle = 70f,
                                useCenter = false, topLeft = topLeft, size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                        }
                    }
                    Text(
                        text = "∞", fontSize = 26.sp, fontWeight = FontWeight.Bold,
                        color = accent.copy(alpha = if (active) 0.65f + 0.35f * pulse else 0.6f)
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Persistent Mode", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            Modifier.size(8.dp).clip(RoundedCornerShape(50.dp))
                                .background(accent.copy(alpha = if (active) pulse else 0.6f))
                        )
                        AnimatedContent(
                            targetState = state.mode,
                            transitionSpec = {
                                (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 3 }) togetherWith
                                    (fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it / 3 })
                            },
                            label = "status"
                        ) { mode ->
                            val labelText = when (mode) {
                                "ACTIVE" -> "Running"
                                "SLEEPING" -> "Sleeping — will wake itself"
                                "PAUSED" -> "Paused"
                                "ESCALATED" -> "Escalated — needs a look"
                                else -> "Off"
                            }
                            if (mode == "ACTIVE") {
                                val centers = remember(labelText) {
                                    var col = 0.0
                                    labelText.map { ch -> val c = col + 0.5; col += 1.0; c }
                                }
                                val w = centers.size.toDouble().coerceAtLeast(1.0)
                                Row {
                                    labelText.forEachIndexed { i, ch ->
                                        val a = CodexMotion.glyphAlpha(centers[i], w, shimmerMs)
                                        Text(
                                            text = ch.toString(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                            color = accent.copy(alpha = (0.25 + 0.75 * a).toFloat())
                                        )
                                    }
                                }
                            } else {
                                Text(labelText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = accent)
                            }
                        }
                    }
                    if (active) {
                        Text(
                            text = "${OmegaPersistentContract.formatElapsedCompact(state, nowSec)} elapsed of ${OmegaPersistentContract.formatDurationShort(state.budgetMinutes)}" +
                                if (overSec > 0) "  ·  +${overSec / 60}:${(overSec % 60).toString().padStart(2, '0')} over" else "",
                            fontSize = 13.sp,
                            color = if (overSec > 0) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                    }
                }
            }

            // Pass dots: filled up to the current pass, current dot breathes while running.
            if (active && state.maxPasses > 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 1..state.maxPasses) {
                        val done = i < state.passNum
                        val current = i == state.passNum
                        Box(
                            Modifier.size(9.dp)
                                .graphicsLayer {
                                    val s = if (current && spinning) 0.8f + 0.35f * pulse else 1f
                                    scaleX = s; scaleY = s
                                }
                                .clip(RoundedCornerShape(50.dp))
                                .background(if (done || current) accent else accent.copy(alpha = 0.18f))
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Pass ${state.passNum.coerceAtLeast(1)}/${state.maxPasses}",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
            }

            if (active && state.goal.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.10f)).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(Modifier.width(3.dp).height(36.dp).clip(RoundedCornerShape(50.dp)).background(accent))
                    Text(state.goal, fontSize = 14.sp, modifier = Modifier.weight(1f))
                }
            }

            // Circuit breaker / last error: calm card, gently pulsing only while ESCALATED.
            if (active && state.lastError.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF43F5E).copy(alpha = if (state.mode == "ESCALATED") 0.10f + 0.06f * pulse else 0.12f))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Outlined.WarningAmber, null, tint = Color(0xFFF43F5E), modifier = Modifier.size(20.dp))
                    Text(state.lastError, fontSize = 13.sp, color = Color(0xFFF43F5E), modifier = Modifier.weight(1f))
                }
            }

            if (state.lastSupervisorAction.isNotBlank() || state.treeNodes > 0) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val badge = OmegaPersistentContract.supervisorBadgeText(state)
                    if (badge.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50.dp))
                                .background(Color(0xFF22D3EE).copy(alpha = 0.18f))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = badge,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF22D3EE)
                            )
                        }
                    }
                    val tree = OmegaPersistentContract.treeSummaryText(state)
                    if (tree.isNotBlank()) {
                        Text(
                            text = tree,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                        )
                    }
                }
                if (state.lastDiagnosis.isNotBlank()) {
                    Text(
                        text = state.lastDiagnosis,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (active) {
                OutlinedTextField(
                    value = steerText,
                    onValueChange = { steerText = it },
                    label = { Text("Steer mid-run (wakes sleep)…") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onSteer(steerText.trim())
                            steerText = ""
                        },
                        enabled = steerText.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) { Text("Steer Now") }
                    OutlinedButton(
                        onClick = {
                            onFollowUp(steerText.trim())
                            steerText = ""
                        },
                        enabled = steerText.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) { Text("Queue Next") }
                }
                if (state.pendingSteers > 0 || state.pendingFollowups > 0) {
                    Text(
                        text = "Pending steers: ${state.pendingSteers} · Follow-ups: ${state.pendingFollowups}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (paused) {
                        Button(onClick = onResume, modifier = Modifier.weight(1f)) { Text("Resume") }
                    } else {
                        Button(onClick = onPause, modifier = Modifier.weight(1f)) { Text("Pause") }
                    }
                    OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f)) { Text("Stop") }
                }
                OutlinedButton(onClick = onOpenMissions, modifier = Modifier.fillMaxWidth()) { Text("Open Missions") }
            } else {
                Text(
                    text = "No persistent mission running. Pick a deadline and a goal to start a 1h–24h ∞ loop.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                )
                Text("Deadline", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OmegaPersistentContract.DURATION_PRESETS_MIN.forEach { minutes ->
                        val selected = minutes == selectedMinutes
                        val chipColor by animateColorAsState(
                            if (selected) Color(0xFF22D3EE) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                            label = "chip"
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50.dp))
                                .background(if (selected) Color(0xFF22D3EE).copy(alpha = 0.18f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                .clickable { selectedMinutes = minutes }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = OmegaPersistentContract.formatDurationShort(minutes),
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = chipColor
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = goalText,
                    onValueChange = { goalText = it },
                    label = { Text("Goal") },
                    placeholder = { Text("What should keep running until it's done?") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4
                )
                Button(
                    onClick = { onStart(goalText.trim(), selectedMinutes) },
                    enabled = goalText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Start ∞")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(L.common.close) }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

/**
 * OpenAI Codex shimmer, replicated from codex-rs/tui/src/summary_shimmer.rs (2026-12-15):
 * START_DELAY 600ms, SWEEP 1s of a 4s interval, FADE 0.1s, REVEAL 0.74s, soft edge 2 columns,
 * half-width max(width*0.25, 3), travel max(1.75*width, width+2*half), position sweep/travel-half,
 * intensity 0.5*(1+cos(pi*distance)), alpha (0.5+0.5*intensity)*opacity. Pixel-parity in a TUI
 * cell grid is impossible in Compose; the exact timing and brightness curve are preserved.
 */
internal object CodexMotion {
    const val HEADING_INTERVAL_MS = 3_500L
    const val FRAME_MS = 32L
    const val START_DELAY_MS = 600L
    const val SWEEP_SECONDS = 1.0
    const val INTERVAL_SECONDS = 4.0
    const val FADE_SECONDS = 0.1
    const val REVEAL_SECONDS = 0.74
    const val SOFT_EDGE_COLUMNS = 2.0
    const val SPINNER_INTERVAL_MS = 100L
    val SPINNER_FRAMES = arrayOf("⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏")

    /** 10-frame braille spinner at 100ms, exactly like activity_indicator/loading_glyph. */
    fun spinnerFrame(elapsedMs: Long): String =
        SPINNER_FRAMES[(elapsedMs / SPINNER_INTERVAL_MS).coerceAtLeast(0).toInt() % SPINNER_FRAMES.size]

    /** Bullet blink from animated_activity_indicator: on/off toggles every 600ms. */
    fun bulletVisible(elapsedMs: Long): Boolean = (elapsedMs / 600L) % 2L == 0L

    /** Brightness (0..1) for one glyph center; outgoing handoff fades in the first 0.1s. */
    fun glyphAlpha(
        center: Double,
        width: Double,
        elapsedMs: Long,
        handoff: Boolean = false
    ): Double {
        val elapsedSec = elapsedMs / 1000.0
        if (handoff && elapsedSec < FADE_SECONDS) {
            return 0.5 * (1.0 - elapsedSec / FADE_SECONDS)
        }
        val sweepTime = if (handoff) elapsedSec else ((elapsedMs - START_DELAY_MS).coerceAtLeast(0) / 1000.0)
        val reveal = if (handoff) (1.08 * elapsedSec / REVEAL_SECONDS - 0.08).coerceAtMost(1.0) else 1.0
        val halfWidth = maxOf(width * 0.25, 3.0)
        val edge = reveal * (width + SOFT_EDGE_COLUMNS)
        val sweep = (sweepTime % INTERVAL_SECONDS).coerceAtMost(SWEEP_SECONDS)
        val travel = maxOf(1.75 * width, width + 2.0 * halfWidth)
        val position = sweep / SWEEP_SECONDS * travel - halfWidth
        val distance = minOf(kotlin.math.abs(center - position) / halfWidth, 1.0)
        val intensity = 0.5 * (1.0 + kotlin.math.cos(kotlin.math.PI * distance))
        val opacity = ((edge - center) / SOFT_EDGE_COLUMNS).coerceIn(0.0, 1.0)
        return (0.5 + 0.5 * intensity) * opacity
    }
}

/** Signal-style meter: [filled] of [total] bars (decoration: the option's title names the level). */
@Composable
private fun LevelBars(filled: Int, total: Int, color: Color) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (i in 1..total) {
            Box(
                Modifier.width(3.dp).height((5 + i * 13 / total).dp).clip(RoundedCornerShape(1.dp))
                    .background(if (i <= filled) color else color.copy(alpha = 0.22f))
            )
        }
    }
}

/**
 * The Antigravity chat's context window (`/context`, the context chip): tokens used of the model's window and what
 * fills it, as the hub last reported. [modelLimit]: the chosen model's window when known (0: the hub's), so a model
 * switch shows its window before its first reply. [onCompact]: a button that sends `/compact`, after a confirmation
 * (an accidental tap would summarize the chat).
 */
@Composable
fun AgyContextDialog(usage: ContextWindowUsage?, modelLimit: Int, onCompact: (() -> Unit)?, onDismiss: () -> Unit) {
    var confirmCompact by remember { mutableStateOf(false) }
    if (confirmCompact && onCompact != null) {
        AlertDialog(
            onDismissRequest = { confirmCompact = false },
            title = { Text(L.chat.agyChatControls.compactThisChat, fontWeight = FontWeight.Bold) },
            text = { Text(L.chat.agyChatControls.antigravitySummarizesTheConversationSo, fontSize = 13.sp) },
            confirmButton = { TextButton(onClick = { onDismiss(); onCompact() }) { Text(L.chat.agyChatControls.compact) } },
            dismissButton = { TextButton(onClick = { confirmCompact = false }) { Text(L.common.cancel) } }
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L.claude.chatControls.contextWindow, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (usage == null || usage.max_context_tokens <= 0) {
                    Text(L.claude.chatControls.contextUsageShowsOnceThisChat, fontSize = 13.sp)
                } else {
                    val max = modelLimit.takeIf { it > 0 } ?: usage.max_context_tokens
                    val fraction = usage.estimated_tokens_used.toDouble() / max
                    Text(
                        L.claude.chatControls.compacttokensOfCompacttokens2TokensUsed(tokens(usage.estimated_tokens_used), tokens(max), (fraction * 100).toInt()),
                        fontSize = 13.sp
                    )
                    UsageBar(L.claude.chatControls.used, fraction, null)
                    if (usage.estimated_after_compaction) {
                        Text(
                            L.chat.agyChatControls.estimatedAfterTheLastCompactionExact,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                        )
                    }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    usage.token_groups.filter { it.num_tokens > 0 }.sortedByDescending { it.num_tokens }.forEach { g ->
                        TokenRow(g.name, g.num_tokens, nested = false)
                        g.children.filter { it.num_tokens > 0 }.sortedByDescending { it.num_tokens }.forEach { c ->
                            TokenRow(c.name, c.num_tokens, nested = true)
                        }
                    }
                    if (onCompact != null) {
                        Text(
                            L.claude.chatControls.sendCompactToSummarizeTheConversation,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (onCompact != null && usage != null) {
                TextButton(onClick = { confirmCompact = true }) { Text(L.chat.agyChatControls.compactNow) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.common.close) } }
    )
}

/** One part of the context and its tokens; TalkBack reads the row as one item. */
@Composable
private fun TokenRow(name: String, count: Int, nested: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (nested) 12.dp else 0.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(name, fontSize = if (nested) 12.sp else 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (nested) 0.75f else 1f))
        Text(tokens(count), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
    }
}
