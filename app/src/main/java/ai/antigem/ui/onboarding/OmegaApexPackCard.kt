package ai.antigem.ui.onboarding

import ai.antigem.data.intake.ApexPackId
import ai.antigem.data.intake.OmegaApexPack
import ai.antigem.data.intake.OmegaIntake
import ai.antigem.ui.missions.OmegaLiveActivityBox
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val ApexCardSurface = Color(0xFF0D1014)
private val ApexCardBorder = Color(0xFF1F2630)
private val ApexAccentCyan = Color(0xFF22D3EE)
private val ApexCardEmerald = Color(0xFF10B981)
private val ApexCardCrimson = Color(0xFFF43F5E)
private val ApexCardTextPrimary = Color(0xFFF4F7FA)
private val ApexCardTextSecondary = Color(0xFF9AA7B8)

@Composable
fun OmegaApexPackCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val home = remember(context) { OmegaIntake.homePath(context) }
    var selected by remember { mutableStateOf(OmegaApexPack.defaultSelection()) }
    var installed by remember { mutableStateOf<Map<ApexPackId, Boolean>>(emptyMap()) }
    var installing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    fun refreshProbe() {
        scope.launch {
            val probe = withContext(Dispatchers.IO) {
                OmegaApexPack.probeInstalled(File(OmegaIntake.homePath(context)))
            }
            installed = probe
            selected = selected.filter { packId -> probe[packId] != true }.toSet()
        }
    }

    LaunchedEffect(Unit) {
        val probe = withContext(Dispatchers.IO) {
            OmegaApexPack.probeInstalled(File(OmegaIntake.homePath(context)))
        }
        installed = probe
        selected = selected.filter { packId -> probe[packId] != true }.toSet()
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ApexCardSurface,
        border = BorderStroke(1.dp, ApexCardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OMEGA Apex Pack",
                        color = ApexCardTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "One-tap install for real Chromium 159, ego-browser, Scrapling, OpenCode & CLI tools.",
                        color = ApexCardTextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )
                }
                IconButton(onClick = { refreshProbe() }) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Refresh installed packs",
                        tint = ApexAccentCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            OmegaApexPack.ALL_PACKS.forEach { pack ->
                val checked = pack.id in selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            selected = if (checked) selected - pack.id else selected + pack.id
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { isChecked ->
                            selected = if (isChecked) selected + pack.id else selected - pack.id
                        },
                        colors = CheckboxDefaults.colors(
                            checkedColor = ApexAccentCyan,
                            uncheckedColor = ApexCardTextSecondary,
                            checkmarkColor = Color.Black
                        )
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = pack.title,
                                color = ApexCardTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (installed[pack.id] == true) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50.dp))
                                        .background(ApexCardEmerald.copy(alpha = 0.12f))
                                        .border(1.dp, ApexCardEmerald, RoundedCornerShape(50.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Outlined.CheckCircle,
                                            contentDescription = null,
                                            tint = ApexCardEmerald,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "INSTALLED",
                                            color = ApexCardEmerald,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = pack.sizeHint,
                            color = ApexAccentCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = pack.subtitle,
                            color = ApexCardTextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            Button(
                onClick = {
                    if (!installing && selected.isNotEmpty()) {
                        installing = true
                        message = null
                        isError = false
                        scope.launch {
                            val result = OmegaIntake.runKernelCommandSuspend(
                                context,
                                "omega-apex-pack",
                                OmegaApexPack.buildInstallCommand(selected, home)
                            )
                            installing = false
                            if (result.ok) {
                                isError = false
                                message = "Installed"
                                val probe = withContext(Dispatchers.IO) {
                                    OmegaApexPack.probeInstalled(File(OmegaIntake.homePath(context)))
                                }
                                installed = probe
                                selected = selected.filter { packId -> probe[packId] != true }.toSet()
                            } else {
                                isError = true
                                message = result.detail
                            }
                        }
                    }
                },
                enabled = !installing && selected.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ApexAccentCyan,
                    contentColor = Color.Black,
                    disabledContainerColor = ApexCardBorder,
                    disabledContentColor = ApexCardTextSecondary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (installing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = Color.Black,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = if (installing) "Installing…" else "Install Selected (${selected.size})",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (message != null) {
                Text(
                    text = message ?: "",
                    color = if (isError) ApexCardCrimson else ApexCardEmerald,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background((if (isError) ApexCardCrimson else ApexCardEmerald).copy(alpha = 0.12f))
                        .border(1.dp, if (isError) ApexCardCrimson else ApexCardEmerald, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }

            OmegaLiveActivityBox(
                nameFilter = { it == "omega-apex-pack" },
                maxLines = 10
            )
        }
    }
}
