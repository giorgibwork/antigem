package ai.antigem.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

val CodexAstraViolet = Color(0xFF7C5CFF)
val CodexAstraHighlight = Color(0xFFF3EEFF)
val CodexAstraCyan = Color(0xFF22D3EE)

private val CODEX_SPINNER_FRAMES = arrayOf("⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏")

internal fun isSystemReducedMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

/**
 * Single-Text 120Hz Codex/Astra shimmer sweep using a GPU linearGradient brush.
 * Zero per-character Text allocations; falls back to static color when Reduced Motion is active.
 */
@Composable
fun CodexShimmerText(
    text: String,
    baseColor: Color,
    highlightColor: Color = CodexAstraHighlight,
    style: TextStyle = TextStyle.Default,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Clip,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { isSystemReducedMotion(context) }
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

    val mergedStyle = if (reducedMotion) {
        style.copy(color = baseColor)
    } else {
        // Codex sweep cadence: 1.15s glide across text every 2.8s
        val cycle = (timeSec % 2.8f) / 2.8f
        val progress = (cycle / 0.45f).coerceIn(0f, 1f)
        val band = 140f
        val startX = -band + progress * 520f
        val brush = Brush.linearGradient(
            colors = listOf(
                baseColor.copy(alpha = 0.72f),
                baseColor,
                highlightColor,
                baseColor,
                baseColor.copy(alpha = 0.72f)
            ),
            start = Offset(startX, 0f),
            end = Offset(startX + band * 1.6f, 0f)
        )
        style.copy(brush = brush)
    }

    Text(
        text = text,
        style = mergedStyle,
        fontSize = fontSize,
        fontWeight = fontWeight,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier
    )
}

/** 10-frame Codex braille spinner at 100ms per frame (static dot under Reduced Motion). */
@Composable
fun CodexBrailleSpinner(
    color: Color = CodexAstraViolet,
    fontSize: TextUnit = 13.sp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { isSystemReducedMotion(context) }
    var frameIdx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        val t0 = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val ms = (now - t0) / 1_000_000L
                frameIdx = ((ms / 100L) % CODEX_SPINNER_FRAMES.size).toFloat()
            }
        }
    }

    Text(
        text = if (reducedMotion) "●" else CODEX_SPINNER_FRAMES[frameIdx.toInt() % CODEX_SPINNER_FRAMES.size],
        fontSize = fontSize,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        color = color,
        modifier = modifier
    )
}

/** Breathing cosmic dual-ring orb for live reasoning/working status indicators. */
@Composable
fun CodexCosmicOrb(
    color: Color = CodexAstraViolet,
    size: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { isSystemReducedMotion(context) }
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

    Canvas(modifier = modifier.size(size)) {
        val pulse = if (reducedMotion) 0.5f else 0.5f * (1f + sin(timeSec * 3.2f))
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val maxR = this.size.minDimension / 2f
        drawCircle(
            color = color.copy(alpha = 0.16f + 0.24f * pulse),
            radius = maxR * (0.72f + 0.28f * pulse),
            center = c
        )
        drawCircle(
            color = color,
            radius = maxR * 0.48f,
            center = c
        )
    }
}
