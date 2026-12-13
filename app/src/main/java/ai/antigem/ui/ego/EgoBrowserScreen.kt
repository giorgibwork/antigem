package ai.antigem.ui.ego

import android.graphics.BitmapFactory
import ai.antigem.data.intake.EgoCdpClient
import ai.antigem.data.intake.EgoCdpProtocol
import ai.antigem.data.intake.OmegaIntake
import ai.antigem.ui.missions.OmegaLiveActivityBox
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val EgoCanvas = Color(0xFF000000)
private val EgoBar = Color(0xFF0D1014)
private val EgoInput = Color(0xFF141920)
private val EgoBorder = Color(0xFF1F2630)
private val EgoAccent = Color(0xFF22D3EE)
private val EgoEmerald = Color(0xFF10B981)
private val EgoAmber = Color(0xFFF59E0B)
private val EgoCrimson = Color(0xFFF43F5E)
private val EgoDockBorder = Color(0xFF2A3441)
private val EgoTextPrimary = Color(0xFFFFFFFF)
private val EgoTextSecondary = Color(0xFF9AA7B8)

/**
 * The real interactive Ego Chromium screen: Termux Chromium 159 driven over
 * OkHttp WebSocket CDP screencast (not Android WebView). The same persistent
 * logged-in profile is shared with the AI agents, so a login done here is a
 * login every agent inherits.
 */
@Composable
fun EgoBrowserScreen(
    isVisible: Boolean,
    onClose: () -> Unit,
    onHandOffToChat: (String) -> Unit,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val client = remember { EgoCdpClient() }
    val state by client.state.collectAsState()

    var urlText by remember { mutableStateOf("") }
    var urlFocused by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("") }
    var starting by remember { mutableStateOf(false) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    DisposableEffect(Unit) {
        onDispose { client.disconnect() }
    }

    LaunchedEffect(isVisible) {
        if (isVisible) {
            val home = OmegaIntake.homePath(context)
            val ok = client.refreshStatus(home)
            if (ok && !client.isSocketOpen) {
                (client.state.value.activeTab ?: client.state.value.tabs.firstOrNull())?.let { client.connectTab(it) }
            }
        }
    }

    // Keep the address bar on the page the user is actually on (link taps
    // navigate the main frame) without overwriting text being edited.
    LaunchedEffect(state.activeTab?.url) {
        if (!urlFocused) {
            val url = state.activeTab?.url.orEmpty()
            if (url.isNotEmpty()) urlText = url
        }
    }

    val sendInput: () -> Unit = {
        if (inputText.isNotEmpty()) {
            client.insertText(inputText)
            inputText = ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EgoCanvas),
    ) {
        // Top bar: back out of Ego, address/search field, reload, back-in-page, status dot.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(EgoBar)
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = EgoTextPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50.dp))
                    .background(EgoInput)
                    .border(1.dp, EgoBorder, RoundedCornerShape(50.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { urlFocused = it.isFocused },
                    textStyle = TextStyle(color = EgoTextPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(EgoAccent),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            val target = EgoCdpProtocol.normalizeUrl(urlText)
                            urlText = target
                            client.navigate(target)
                            focusManager.clearFocus()
                        },
                    ),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (urlText.isEmpty()) {
                                Text(
                                    text = "Search or type URL",
                                    color = EgoTextSecondary,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
            }
            IconButton(onClick = { client.reload() }) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Reload page",
                    tint = EgoTextPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = { client.goBack() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back in page",
                    tint = EgoTextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (state.connected) EgoEmerald else EgoAmber),
            )
        }

        // Tab & Agent Space strip: the shared Chrome 159 tabs, new tab, hand off to chat.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(EgoBar)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val activeTabId = state.activeTab?.id
            state.tabs.forEach { tab ->
                val isActive = tab.id == activeTabId
                val spaceName = state.spacesByTargetId[tab.id]
                val label = tab.title.ifBlank {
                    tab.url.substringAfter("://").substringBefore("/").ifBlank { "Tab" }
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(EgoInput)
                        .border(
                            1.dp,
                            if (isActive) EgoAccent else EgoBorder,
                            RoundedCornerShape(50.dp),
                        )
                        .clickable { scope.launch { client.connectTab(tab) } }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = label,
                        color = if (isActive) EgoTextPrimary else EgoTextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (spaceName != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50.dp))
                                .background(EgoEmerald.copy(alpha = 0.15f))
                                .border(1.dp, EgoEmerald, RoundedCornerShape(50.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "AGENT·$spaceName",
                                color = EgoEmerald,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                    if (state.tabs.size > 1 || spaceName != null) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close tab",
                            tint = EgoTextSecondary,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable {
                                    scope.launch {
                                        val currentSpaceName = spaceName
                                        if (currentSpaceName != null) {
                                            client.killSpace(tab.id, currentSpaceName, OmegaIntake.homePath(context))
                                        } else {
                                            client.closeTab(tab.id)
                                        }
                                    }
                                },
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50.dp))
                    .background(EgoInput)
                    .border(1.dp, EgoBorder, RoundedCornerShape(50.dp))
                    .clickable { scope.launch { client.createTab() } }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "New Tab",
                    tint = EgoAccent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "New Tab",
                    color = EgoTextPrimary,
                    fontSize = 12.sp,
                    maxLines = 1,
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50.dp))
                    .background(EgoAccent)
                    .clickable {
                        onHandOffToChat(
                            "Use ego-browser on my logged-in Chrome 159 session " +
                                "(http://127.0.0.1:19333) — active tab: ${state.activeTab?.url ?: ""}"
                        )
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "Hand Off",
                    color = Color.Black,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }

        // Main interactive Chrome viewport (CDP screencast frames, never a WebView).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(EgoCanvas),
            contentAlignment = Alignment.Center,
        ) {
            if (!state.connected) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = EgoBar,
                    border = BorderStroke(1.dp, EgoBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Language,
                            contentDescription = null,
                            tint = EgoAccent,
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = "Ego Chromium Offline",
                            color = EgoTextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Real Chrome 159 (not WebView) — log in once, all agents inherit your session.",
                            color = EgoTextSecondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = {
                                if (!starting) {
                                    starting = true
                                    scope.launch {
                                        try {
                                            val home = OmegaIntake.homePath(context)
                                            OmegaIntake.runKernelCommandSuspend(
                                                context,
                                                "ego-chromium-start",
                                                EgoCdpProtocol.buildChromiumLaunchCommand(home),
                                            )
                                            if (client.refreshStatus(home)) {
                                                client.state.value.tabs.firstOrNull()?.let {
                                                    client.connectTab(it)
                                                }
                                            }
                                        } finally {
                                            starting = false
                                        }
                                    }
                                }
                            },
                            enabled = !starting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EgoAccent,
                                contentColor = Color.Black,
                            ),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            if (starting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = Color.Black,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(text = "Starting Chromium…", fontWeight = FontWeight.Bold)
                            } else {
                                Text(text = "Start Chromium", fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val home = OmegaIntake.homePath(context)
                                    if (client.refreshStatus(home)) {
                                        client.state.value.tabs.firstOrNull()?.let {
                                            client.connectTab(it)
                                        }
                                    }
                                }
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = EgoAccent),
                            border = BorderStroke(1.dp, EgoBorder),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Refresh")
                        }
                        state.statusMessage?.takeIf { it.isNotBlank() }?.let { message ->
                            Text(
                                text = message,
                                color = EgoCrimson,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                        OmegaLiveActivityBox(
                            nameFilter = { it == "ego-chromium-start" },
                            maxLines = 5,
                        )
                    }
                }
            } else {
                val frameBytes = state.frameJpeg
                val bitmap = remember(frameBytes) {
                    frameBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                }
                if (bitmap != null) {
                    val ratio = (state.frameWidth.toFloat() / state.frameHeight.coerceAtLeast(1).toFloat()).coerceIn(0.3f, 2.5f)
                    Image(
                        bitmap = bitmap,
                        contentDescription = "Chrome 159 viewport",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .aspectRatio(ratio)
                            .fillMaxSize()
                            .onSizeChanged { canvasSize = it }
                            .pointerInput(state.frameWidth, state.frameHeight) {
                                detectTapGestures { offset ->
                                    val pt = EgoCdpProtocol.mapTouchToViewport(
                                        offset.x,
                                        offset.y,
                                        canvasSize.width.toFloat(),
                                        canvasSize.height.toFloat(),
                                        state.frameWidth,
                                        state.frameHeight,
                                    )
                                    client.tap(pt.x, pt.y)
                                }
                            }
                            .pointerInput(state.frameWidth, state.frameHeight) {
                                detectVerticalDragGestures { change, dragAmount ->
                                    change.consume()
                                    client.scroll(
                                        state.frameWidth / 2,
                                        state.frameHeight / 2,
                                        (-dragAmount * 2.0).toDouble(),
                                    )
                                }
                            },
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(color = EgoAccent)
                        Text(
                            text = "Connecting to Chrome 159 viewport…",
                            color = EgoTextSecondary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                        state.browserVersion?.let { version ->
                            Text(text = version, color = EgoAccent, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Bottom input / login dock: type straight into the focused page field.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(EgoBar)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(EgoDockBorder),
            )
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(EgoInput)
                        .border(1.dp, EgoBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = TextStyle(color = EgoTextPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(EgoAccent),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                sendInput()
                                focusManager.clearFocus()
                            },
                        ),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (inputText.isEmpty()) {
                                    Text(
                                        text = "Type into focused field (email, 2FA, search)…",
                                        color = EgoTextSecondary,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                }
                IconButton(onClick = sendInput) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = "Type into page",
                        tint = EgoAccent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(EgoInput)
                        .border(1.dp, EgoBorder, RoundedCornerShape(10.dp))
                        .clickable { client.pressEnter() }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "Enter", color = EgoTextPrimary, fontSize = 12.sp, maxLines = 1)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(EgoInput)
                        .border(1.dp, EgoBorder, RoundedCornerShape(10.dp))
                        .clickable { client.pressBackspace() }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "⌫", color = EgoTextPrimary, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
    }
}
