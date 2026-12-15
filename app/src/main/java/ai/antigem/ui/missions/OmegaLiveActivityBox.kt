package ai.antigem.ui.missions

import ai.antigem.data.run.RunEntry
import ai.antigem.data.run.RunManager
import ai.antigem.data.run.RunPanel
import ai.antigem.data.run.RunStatus
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val LiveCanvas = Color(0xFF000000)
private val LiveSurface = Color(0xFF0D1014)
private val LiveBorder = Color(0xFF1F2630)
private val LiveCyan = Color(0xFF22D3EE)
private val LiveEmerald = Color(0xFF10B981)
private val LiveCrimson = Color(0xFFF43F5E)
private val LiveTextPrimary = Color(0xFFF4F7FA)
private val LiveTextSecondary = Color(0xFF9AA7B8)

/**
 * Real-time watchdog card wired straight to RunManager.runs + RunManager.recentOutput().
 * Shows live elapsed seconds, the last 10 lines of actual terminal output (refreshing every 1s
 * while RUNNING), and a 1-tap "Watch Live" button jumping straight to RunPanel.
 */
@Composable
fun OmegaLiveActivityBox(
    nameFilter: (String) -> Boolean = { it.startsWith("omega-") || it.startsWith("ego-") },
    maxLines: Int = 10,
    modifier: Modifier = Modifier
) {
    val runs by RunManager.runs.collectAsState()
    val tracked: RunEntry = remember(runs) {
        runs.lastOrNull { it.status == RunStatus.RUNNING && nameFilter(it.name) }
            ?: runs.lastOrNull { nameFilter(it.name) }
    } ?: return

    var nowMs by remember(tracked.id) { mutableLongStateOf(System.currentTimeMillis()) }
    var tail by remember(tracked.id) { mutableStateOf("") }

    LaunchedEffect(tracked.id, tracked.status) {
        while (true) {
            nowMs = System.currentTimeMillis()
            tail = RunManager.recentOutput(tracked.id, maxLines = maxLines)
            if (tracked.status != RunStatus.RUNNING) break
            delay(1000)
        }
    }

    val elapsedSec = (((tracked.finishedAt ?: nowMs) - tracked.startedAt).coerceAtLeast(0L) / 1000L)
    val accent = when (tracked.status) {
        RunStatus.RUNNING -> LiveCyan
        RunStatus.SUCCEEDED -> LiveEmerald
        RunStatus.FAILED, RunStatus.STOPPED -> LiveCrimson
    }
    val statusLabel = when (tracked.status) {
        RunStatus.RUNNING -> "LIVE · ${elapsedSec}s"
        RunStatus.SUCCEEDED -> "DONE · ${elapsedSec}s"
        RunStatus.FAILED -> "FAILED (exit ${tracked.exitCode ?: "?"}) · ${elapsedSec}s"
        RunStatus.STOPPED -> "STOPPED · ${elapsedSec}s"
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = LiveSurface,
        border = BorderStroke(1.dp, if (tracked.status == RunStatus.RUNNING) LiveCyan else LiveBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tracked.name,
                        color = LiveTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = statusLabel,
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(LiveCanvas)
                        .border(1.dp, accent, RoundedCornerShape(50.dp))
                        .clickable { RunPanel.show(runId = tracked.id) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Watch Live",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(LiveCanvas)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = tail.ifBlank {
                        if (tracked.status == RunStatus.RUNNING) "Running command… waiting for first output" else "(no console output)"
                    },
                    color = LiveTextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
