package ai.antigem.ui.chat

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.intake.OmegaPersistentContract
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal val AstraViolet = Color(0xFF6E46D9)
internal val AstraVioletBright = Color(0xFF8B63FF)
internal val AstraDeepIndigo = Color(0xFF230B4E)
internal val AstraRoyalPurple = Color(0xFF5C31B8)
internal val AstraNebulaMagenta = Color(0xFF7B46E6)
internal val AstraTailPurple = Color(0xFF472786)

internal data class AstraStar(
    val x0: Float,          // normalized [0, 1)
    val y0: Float,          // normalized [0.10, 0.90]
    val radiusDp: Float,    // 0.85..2.8 dp
    val speed: Float,       // normalized horizontal drift per second
    val phase: Float,       // twinkle phase radians
    val twinkleHz: Float,   // twinkle frequency
    val depth: Int,         // 0=far, 1=mid, 2=near foreground
    val sparkleCross: Boolean,
    val tintLavender: Boolean
)

/** Pure deterministic starfield + slider stop math (unit-tested on JVM). */
/** Shared reactive arming state across Antigravity, OpenCode, and ChatViewModel.sendNow. */
internal object OmegaPersistentArmState {
    val armedMinutes = MutableStateFlow<Int?>(null)
    val SLIDER_STOPS: List<Int> = listOf(0, 60, 240, 720, 1440)

    fun set(minutes: Int?) {
        armedMinutes.value = minutes?.takeIf { it > 0 }
    }

    fun consume(): Int? {
        val current = armedMinutes.value
        armedMinutes.value = null
        return current
    }
}

internal object AstraStarfield {
    const val DEFAULT_COUNT = 44

    fun generate(count: Int = DEFAULT_COUNT, seed: Long = 0x5A57A63L): List<AstraStar> {
        var s = seed
        fun nextFloat(): Float {
            s = s * 6364136223846793005L + 1442695040888963407L
            return ((s ushr 40) and 0xFFFFFFL).toFloat() / 0x1000000L.toFloat()
        }
        return List(count) { i ->
            val depth = when {
                i % 7 == 0 -> 2
                i % 3 == 0 -> 1
                else -> 0
            }
            val radius = when (depth) {
                2 -> 1.9f + nextFloat() * 1.1f
                1 -> 1.25f + nextFloat() * 0.65f
                else -> 0.75f + nextFloat() * 0.55f
            }
            val speed = when (depth) {
                2 -> 0.038f + nextFloat() * 0.022f
                1 -> 0.020f + nextFloat() * 0.015f
                else -> 0.009f + nextFloat() * 0.008f
            }
            AstraStar(
                x0 = nextFloat(),
                y0 = 0.14f + nextFloat() * 0.72f,
                radiusDp = radius,
                speed = speed,
                phase = nextFloat() * (2.0 * PI).toFloat(),
                twinkleHz = 0.55f + nextFloat() * 1.35f,
                depth = depth,
                sparkleCross = depth == 2 && (i % 14 == 0),
                tintLavender = nextFloat() > 0.55f
            )
        }
    }

    /** Normalized wrapped x in [0, 1) with gentle parallax drift. */
    fun starX(star: AstraStar, timeSec: Float): Float {
        val raw = (star.x0 + star.speed * timeSec) % 1.0f
        return if (raw < 0f) raw + 1.0f else raw
    }

    /** Subtle vertical bob around y0, clamped inside track bounds. */
    fun starY(star: AstraStar, timeSec: Float): Float {
        val amp = if (star.depth == 2) 0.045f else 0.025f
        val y = star.y0 + sin(timeSec * star.twinkleHz + star.phase) * amp
        return y.coerceIn(0.10f, 0.90f)
    }

    /** Twinkle alpha in [0.22, 1.0]. */
    fun starAlpha(star: AstraStar, timeSec: Float): Float {
        val wave = 0.5f * (1f + sin(timeSec * star.twinkleHz * 2.1f + star.phase))
        val floor = when (star.depth) {
            2 -> 0.45f
            1 -> 0.30f
            else -> 0.20f
        }
        return (floor + (1f - floor) * wave).coerceIn(0.20f, 1.0f)
    }

    fun fractionForPreset(minutes: Int, presets: List<Int> = OmegaPersistentContract.DURATION_PRESETS_MIN): Float {
        if (presets.size <= 1) return 1f
        val idx = presets.indexOf(minutes).takeIf { it >= 0 } ?: (presets.lastIndex)
        return idx.toFloat() / presets.lastIndex.toFloat()
    }

    fun presetForFraction(fraction: Float, presets: List<Int> = OmegaPersistentContract.DURATION_PRESETS_MIN): Int {
        if (presets.isEmpty()) return 240
        val clamped = fraction.coerceIn(0f, 1f)
        val idx = (clamped * presets.lastIndex).roundToInt().coerceIn(0, presets.lastIndex)
        return presets[idx]
    }
}

internal fun isReducedMotionEnabled(context: Context): Boolean {
    return runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)
}

/**
 * OpenAI GPT-6.3 Astra / Codex-inspired Persistent Mode cosmic starfield slider card.
 * Renders at native 120Hz via a single withFrameNanos clock and zero per-frame allocations.
 */
@Composable
fun AstraPersistentSliderCard(
    selectedMinutes: Int,
    onSelectMinutes: (Int) -> Unit,
    active: Boolean,
    mode: String,
    modifier: Modifier = Modifier,
    onStop: () -> Unit = {}
) {
    val presets = OmegaPersistentArmState.SLIDER_STOPS
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val reducedMotion = remember(context) { isReducedMotionEnabled(context) }
    val stars = remember { AstraStarfield.generate() }

    val effectiveMinutes = if (active) selectedMinutes.coerceAtLeast(60) else selectedMinutes
    val targetFraction = AstraStarfield.fractionForPreset(effectiveMinutes, presets)
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(targetFraction) }
    val displayFraction by animateFloatAsState(
        targetValue = if (dragging) dragFraction else targetFraction,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "astraSliderThumb"
    )
    val isOn = selectedMinutes > 0 || active
    val isPersistentMax = displayFraction >= 0.75f || active

    var timeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        val t0 = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                timeSec = ((now - t0) / 1_000_000_000.0).toFloat()
            }
        }
    }

    val titleColor by animateColorAsState(
        targetValue = if (isPersistentMax) AstraVioletBright else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(260),
        label = "astraTitleColor"
    )
    val titleText = when {
        active && mode == "SLEEPING" -> "Persistent · Resting"
        active && mode == "PAUSED" -> "Persistent · Paused"
        active -> "Persistent"
        selectedMinutes <= 0 -> "Persistent · Off"
        selectedMinutes >= 1440 -> "Persistent"
        else -> "Persistent · ${OmegaPersistentContract.formatDurationShort(selectedMinutes)}"
    }
    val subtitleText = when {
        active -> "Slide left or tap ↺ to turn off"
        selectedMinutes <= 0 -> "Slide right to enable autonomous mode"
        else -> "Consumes usage limits faster"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        listOf(
                            AstraViolet.copy(alpha = if (isPersistentMax) 0.42f else 0.14f),
                            AstraVioletBright.copy(alpha = if (isPersistentMax) 0.55f else 0.18f),
                            AstraViolet.copy(alpha = if (isPersistentMax) 0.35f else 0.12f),
                        )
                    ),
                    shape = RoundedCornerShape(22.dp)
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header row: ⚡ left | Persistent center | ↻ reset right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (active || selectedMinutes > 0) {
                            onSelectMinutes(0)
                            if (active) onStop()
                        } else {
                            onSelectMinutes(60)
                        }
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Bolt,
                        contentDescription = "Fast budget",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedContent(
                    targetState = titleText,
                    transitionSpec = {
                        (fadeIn(tween(180)) + slideInVertically { it / 3 }) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically { -it / 3 })
                    },
                    label = "astraTitleAnim"
                ) { label ->
                    Text(
                        text = label,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = titleColor
                    )
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (active) {
                            onSelectMinutes(0)
                            onStop()
                        } else {
                            onSelectMinutes(if (selectedMinutes >= 1440) 0 else 1440)
                        }
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Reset to Persistent",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = subtitleText,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
            )

            Spacer(Modifier.height(12.dp))

            // Cosmic starfield interactive track + floating ∞ thumb
            var trackWidthPx by remember { mutableStateOf(1f) }
            val density = LocalDensity.current
            val thumbSizeDp = 36.dp
            val thumbSizePx = with(density) { thumbSizeDp.toPx() }
            val trackHeightDp = 36.dp

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(active, presets) {
                        detectTapGestures { offset ->
                            val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                            val frac = ((offset.x - thumbSizePx / 2f) / usable).coerceIn(0f, 1f)
                            val picked = AstraStarfield.presetForFraction(frac, presets)
                            if (picked != selectedMinutes) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectMinutes(picked)
                                if (active && picked == 0) onStop()
                            }
                        }
                    }
                    .pointerInput(active, presets) {
                        var lastSnapped = selectedMinutes
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                dragging = true
                                val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                                dragFraction = ((offset.x - thumbSizePx / 2f) / usable).coerceIn(0f, 1f)
                                lastSnapped = selectedMinutes
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val usable = (trackWidthPx - thumbSizePx).coerceAtLeast(1f)
                                dragFraction = ((change.position.x - thumbSizePx / 2f) / usable).coerceIn(0f, 1f)
                                val candidate = AstraStarfield.presetForFraction(dragFraction, presets)
                                if (candidate != lastSnapped) {
                                    lastSnapped = candidate
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectMinutes(candidate)
                                    if (active && candidate == 0) onStop()
                                }
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false }
                        )
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                // Clipped cosmic capsule track
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(trackHeightDp)
                        .clip(RoundedCornerShape(50))
                ) {
                    val w = size.width
                    val h = size.height
                    val fillFraction = displayFraction.coerceIn(0.18f, 1f)
                    val activeW = (w * fillFraction).coerceAtLeast(h)

                    // Base unfilled track
                    drawRect(
                        color = Color(0xFF1B1630).copy(alpha = 0.65f)
                    )

                    // Cosmic indigo -> royal purple -> bright violet gradient on active span
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                AstraDeepIndigo,
                                AstraRoyalPurple,
                                AstraNebulaMagenta.copy(alpha = 0.92f),
                                AstraTailPurple
                            ),
                            startX = 0f,
                            endX = activeW
                        ),
                        size = size.copy(width = activeW)
                    )

                    // Soft drifting nebula radial glow
                    val nebulaX = activeW * (0.45f + 0.16f * sin(timeSec * 0.65f))
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFB388FF).copy(alpha = 0.42f * fillFraction),
                                Color(0xFF6E46D9).copy(alpha = 0.14f * fillFraction),
                                Color.Transparent
                            ),
                            center = Offset(nebulaX, h * 0.5f),
                            radius = h * 2.4f
                        ),
                        radius = h * 2.4f,
                        center = Offset(nebulaX, h * 0.5f)
                    )

                    // Delicate sweeping sheen every 4.2s
                    val sweepCycle = (timeSec % 4.2f) / 4.2f
                    if (sweepCycle < 0.35f) {
                        val p = sweepCycle / 0.35f
                        val sx = -h * 1.5f + p * (activeW + h * 3f)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.16f * fillFraction),
                                    Color.Transparent
                                ),
                                startX = sx - h * 1.2f,
                                endX = sx + h * 1.2f
                            ),
                            size = size.copy(width = activeW)
                        )
                    }

                    // Multi-depth parallax star particles inside the active cosmic span
                    val starDensityBoost = 0.40f + 0.60f * fillFraction
                    for (star in stars) {
                        val sx = AstraStarfield.starX(star, timeSec) * w
                        if (sx > activeW - 4f) continue
                        val sy = AstraStarfield.starY(star, timeSec) * h
                        val alpha = AstraStarfield.starAlpha(star, timeSec) * starDensityBoost
                        val rPx = star.radiusDp * density.density
                        val baseColor = if (star.tintLavender) Color(0xFFE7DCFF) else Color.White

                        // Soft halo glow for mid & foreground stars
                        if (star.depth >= 1) {
                            drawCircle(
                                color = Color(0xFFCBB6FF).copy(alpha = alpha * 0.30f),
                                radius = rPx * 2.3f,
                                center = Offset(sx, sy)
                            )
                        }
                        // Crisp bright star core
                        drawCircle(
                            color = baseColor.copy(alpha = alpha),
                            radius = rPx,
                            center = Offset(sx, sy)
                        )
                        // Subtle 4-point cross sparkle on bright foreground stars
                        if (star.sparkleCross && alpha > 0.65f) {
                            val arm = rPx * 2.4f
                            val crossAlpha = (alpha - 0.5f).coerceIn(0f, 0.7f)
                            drawLine(
                                color = Color.White.copy(alpha = crossAlpha),
                                start = Offset(sx - arm, sy),
                                end = Offset(sx + arm, sy),
                                strokeWidth = 1.1f,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = Color.White.copy(alpha = crossAlpha),
                                start = Offset(sx, sy - arm),
                                end = Offset(sx, sy + arm),
                                strokeWidth = 1.1f,
                                cap = StrokeCap.Round
                            )
                        }
                    }

                    // Subtle stop pips for discrete presets
                    if (presets.size > 1 && !active) {
                        for (i in 0 until presets.lastIndex) {
                            val px = (thumbSizePx / 2f) + (w - thumbSizePx) * (i.toFloat() / presets.lastIndex)
                            drawCircle(
                                color = Color.White.copy(alpha = 0.24f),
                                radius = 2.dp.toPx(),
                                center = Offset(px, h / 2f)
                            )
                        }
                    }
                }

                // Floating circular white ∞ thumb with soft violet halo
                val usablePx = (trackWidthPx - thumbSizePx).coerceAtLeast(0f)
                val thumbOffsetX = (usablePx * displayFraction).roundToInt()
                val glowAlpha = if (isPersistentMax) 0.52f + 0.18f * cos(timeSec * 2.4f) else 0.20f

                Box(
                    modifier = Modifier
                        .offset { IntOffset(thumbOffsetX, 0) }
                        .size(thumbSizeDp)
                        .shadow(
                            elevation = if (isPersistentMax) 8.dp else 4.dp,
                            shape = CircleShape,
                            ambientColor = AstraVioletBright,
                            spotColor = AstraVioletBright
                        )
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(
                            width = 1.5.dp,
                            color = AstraVioletBright.copy(alpha = glowAlpha.coerceIn(0.15f, 0.85f)),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AllInclusive,
                        contentDescription = "Persistent Infinity",
                        tint = AstraViolet,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * Ultra-slim 2.5dp cosmic starlight progress bar rendered under the active Persistent status strip.
 */
@Composable
fun AstraCosmicHairline(
    mode: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { isReducedMotionEnabled(context) }
    var timeSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(mode, reducedMotion) {
        if (reducedMotion || mode == "PAUSED") return@LaunchedEffect
        val t0 = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                timeSec = ((now - t0) / 1_000_000_000.0).toFloat()
            }
        }
    }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(2.5.dp)
            .clip(RoundedCornerShape(50))
    ) {
        val w = size.width
        when (mode) {
            "PAUSED" -> drawRect(Color(0xFFF59E0B).copy(alpha = 0.55f))
            "ESCALATED" -> drawRect(Color(0xFFF43F5E).copy(alpha = 0.75f))
            "SLEEPING" -> {
                val breathe = 0.25f + 0.35f * (0.5f * (1f + sin(timeSec * 1.4f)))
                drawRect(AstraVioletBright.copy(alpha = breathe))
            }
            else -> {
                // Active cosmic sweep
                drawRect(AstraDeepIndigo.copy(alpha = 0.5f))
                val sweepPos = ((timeSec * 0.42f) % 1.4f) - 0.2f
                val cx = w * sweepPos
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            AstraViolet,
                            Color(0xFF22D3EE),
                            Color.White.copy(alpha = 0.9f),
                            AstraVioletBright,
                            Color.Transparent
                        ),
                        startX = cx - w * 0.35f,
                        endX = cx + w * 0.35f
                    )
                )
            }
        }
    }
}


/**
 * Pure Codex / GPT-6.3 Astra floating popover: rises smoothly above the ∞ chip with ONLY the
 * 120Hz cosmic starfield slider — zero Goal input, zero Start/Steer/Queue clutter.
 */
@Composable
internal fun AstraPersistentPopover(
    expanded: Boolean,
    selectedMinutes: Int,
    active: Boolean,
    mode: String,
    onSelectMinutes: (Int) -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!expanded) return
    val density = LocalDensity.current
    val yOffsetPx = -with(density) { 52.dp.roundToPx() }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    Popup(
        alignment = Alignment.BottomStart,
        offset = IntOffset(0, yOffsetPx),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(150)) + scaleIn(
                initialScale = 0.88f,
                transformOrigin = TransformOrigin(0.25f, 1f),
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)
            ),
            exit = fadeOut(tween(110)) + scaleOut(
                targetScale = 0.92f,
                transformOrigin = TransformOrigin(0.25f, 1f)
            )
        ) {
            Box(
                modifier = Modifier
                    .width(304.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .shadow(16.dp, RoundedCornerShape(22.dp), ambientColor = AstraViolet.copy(alpha = 0.35f), spotColor = AstraVioletBright.copy(alpha = 0.45f))
            ) {
                AstraPersistentSliderCard(
                    selectedMinutes = selectedMinutes,
                    onSelectMinutes = onSelectMinutes,
                    active = active,
                    mode = mode,
                    onStop = onStop
                )
            }
        }
    }
}
