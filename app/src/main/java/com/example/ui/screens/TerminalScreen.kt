package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import kotlinx.coroutines.delay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import com.example.R
import com.example.ai.ChatMessage
import com.example.browser.DomElement
import com.example.browser.ExnessDomainPolicy
import com.example.ui.AnalysisUiState
import com.example.ui.TronViewModel
import com.example.ui.components.ChatPanelWithYouTube
import com.example.ui.components.LiveTradeDeckSheetContent
import com.example.ui.components.TronAvatarImage
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberTarget
import com.example.ui.theme.CrimsonBear
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldBull

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TerminalScreen(
    viewModel: TronViewModel,
    onOpenAnalystTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val browserState by viewModel.webController.state.collectAsStateWithLifecycle()
    val analysisState by viewModel.analysisState.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val isStreaming by viewModel.isChatStreaming.collectAsStateWithLifecycle()
    val liveTerminal by viewModel.webController.liveTerminal.collectAsStateWithLifecycle()
    val lastAnalysis by viewModel.lastAnalysis.collectAsStateWithLifecycle()
    val isExecuting by viewModel.isExecutingOrder.collectAsStateWithLifecycle()
    val instantArmed by viewModel.instantExecutionArmed.collectAsStateWithLifecycle()
    val maxLotCap by viewModel.maxLotCap.collectAsStateWithLifecycle()
    val session by viewModel.sessionState.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val isMuted by viewModel.isMuted.collectAsStateWithLifecycle()
    val isAlwaysListening by viewModel.isAlwaysListening.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val audioLevel by viewModel.audioLevel.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val voiceAvailable by viewModel.voiceAvailable.collectAsStateWithLifecycle()
    val voiceStatus by viewModel.voiceStatus.collectAsStateWithLifecycle()
    val isContinuousThinking by viewModel.isContinuousThinking.collectAsStateWithLifecycle()
    val latestLiveThought by viewModel.latestLiveThought.collectAsStateWithLifecycle()
    val activeVoiceName by viewModel.activeVoiceName.collectAsStateWithLifecycle()
    val activeYouTubeUrl by viewModel.activeYouTubeUrl.collectAsStateWithLifecycle()
    val activeYouTubeTitle by viewModel.activeYouTubeTitle.collectAsStateWithLifecycle()
    val activeMediaKind by viewModel.activeMediaKind.collectAsStateWithLifecycle()
    val autoPlayFirstTrigger by viewModel.autoPlayFirstTrigger.collectAsStateWithLifecycle()

    var urlDraft by remember(browserState.currentUrl) { mutableStateOf(browserState.currentUrl) }
    var showElementsSheet by remember { mutableStateOf(false) }
    var showCopilotSheet by remember { mutableStateOf(false) }
    var showTradeDeckSheet by remember { mutableStateOf(false) }
    var showExtraControls by remember { mutableStateOf(false) }
    var voiceFeedbackError by remember { mutableStateOf<String?>(null) }
    var didRequestMicOnce by remember { mutableStateOf(false) }

    val activateAlwaysOn: () -> Unit = {
        voiceFeedbackError = null
        viewModel.configureAlwaysOnVoice(
            permissionGranted = true,
            onFatalError = { err -> voiceFeedbackError = err },
        )
    }

    val systemVoiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotBlank()) {
                viewModel.sendCopilotPrompt(spoken, fromVoice = true)
            }
        }
        if (viewModel.isAlwaysListening.value) {
            viewModel.restartVoiceListeningNow()
        }
    }

    val launchSystemVoicePrompt: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Tron AI")
        }
        try {
            systemVoiceLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            voiceFeedbackError = "No voice recognition app installed on this device. Use chat text instead."
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            activateAlwaysOn()
        } else {
            viewModel.setAlwaysListening(false)
            voiceFeedbackError = "Mic permission off. Tap the mic button whenever you want hands-free listening."
        }
    }

    // Start always-on hands-free listening by default when Terminal launches
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            activateAlwaysOn()
        } else if (!didRequestMicOnce) {
            didRequestMicOnce = true
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Resume/pause voice recognition cleanly with app lifecycle (e.g. after granting mic permission in Settings)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.onAppForegroundChanged(true)
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted && viewModel.isAlwaysListening.value) {
                        activateAlwaysOn()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.onAppForegroundChanged(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(browserState.isLoading, browserState.progress, browserState.currentUrl) {
        if (!browserState.isLoading && browserState.progress == 100) {
            viewModel.onExnessPageOpened(browserState.currentUrl)
        }
    }

    LaunchedEffect(voiceFeedbackError) {
        if (voiceFeedbackError != null) {
            delay(4000L)
            voiceFeedbackError = null
        }
    }

    LaunchedEffect(browserState.lastActionStatus) {
        if (browserState.lastActionStatus != null) {
            delay(2500L)
            viewModel.webController.clearActionStatus()
        }
    }

    val retainedWebView = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            viewModel.webController.attach(this)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Exness-Locked URL bar + status badge
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TronAvatarImage(size = 32.dp)
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Exness HTTPS lock",
                                tint = EmeraldBull,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        textStyle = MaterialTheme.typography.labelMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        placeholder = {
                            Text(
                                text = "https://my.exness.com",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(
                            onGo = { viewModel.webController.navigateTo(urlDraft) },
                        ),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPulse,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("exness_url_input"),
                    )
                    IconButton(
                        onClick = { showExtraControls = !showExtraControls },
                        modifier = Modifier.testTag("toggle_terminal_chrome_button"),
                    ) {
                        Icon(
                            imageVector = if (showExtraControls) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (showExtraControls) "Collapse browser controls" else "Expand browser controls",
                            tint = CyanPulse,
                        )
                    }
                }

                // Quick Exness Bookmarks (collapsible to maximize live chart height)
                if (showExtraControls) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ExnessDomainPolicy.quickBookmarks.forEach { bm ->
                            val active = browserState.currentUrl.startsWith(bm.url.removeSuffix("/"))
                            Surface(
                                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (active) CyanPulse.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier.clickable {
                                    viewModel.webController.navigateTo(bm.url)
                                },
                            ) {
                                Text(
                                    text = bm.title,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (active) CyanPulse else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        if (browserState.isLoading) {
            LinearProgressIndicator(
                progress = { browserState.progress / 100f },
                color = CyanPulse,
                trackColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }

        // Boss Out / Active Trading Plan Live Strip
        if (session.bossOutEnabled || session.isActive) {
            Surface(
                color = if (session.bossOutEnabled) AmberContainer else MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (session.bossOutEnabled) viewModel.setBossOutMode(false)
                    }
                    .testTag("terminal_boss_out_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = buildString {
                            if (session.bossOutEnabled) append("BOSS OUT ON (Tap to turn off)")
                            if (session.bossOutEnabled && session.isActive) append("  •  ")
                            if (session.isActive) append("Stops in ${session.formatRemaining()}")
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (session.bossOutEnabled) AmberTarget else EmeraldBull,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Blocked external domain alert banner
        browserState.blockedDomainAlert?.let { blockedHost ->
            Surface(
                color = CrimsonContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.webController.clearBlockedAlert() },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Blocked site",
                        tint = CrimsonBear,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.blocked_domain_message, blockedHost),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Main-frame load error banner
        browserState.pageError?.let { errorMsg ->
            Surface(
                color = AmberContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Page load issue",
                        tint = AmberTarget,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            viewModel.webController.clearPageError()
                            viewModel.webController.reload()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Retry loading Exness",
                            tint = AmberTarget,
                        )
                    }
                }
            }
        }

        // Live Exness WebView
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            AndroidView(
                factory = { retainedWebView },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("exness_webview"),
            )

            // Subtle auto-dismissing status pill at bottom center so it never covers Exness buttons
            browserState.lastActionStatus?.let { status ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(8.dp)
                        .clickable { viewModel.webController.clearActionStatus() },
                ) {
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanPulse,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Browser navigation + zoom + scroll toolbar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                if (showExtraControls) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        IconButton(
                            onClick = { viewModel.webController.goBack() },
                            enabled = browserState.canGoBack,
                            modifier = Modifier.testTag("browser_back_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        IconButton(
                            onClick = { viewModel.webController.goForward() },
                            enabled = browserState.canGoForward,
                            modifier = Modifier.testTag("browser_forward_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward")
                        }
                        IconButton(
                            onClick = { viewModel.webController.reload() },
                            modifier = Modifier.testTag("browser_reload_button"),
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reload Exness page")
                        }
                        IconButton(
                            onClick = { viewModel.webController.goHome() },
                            modifier = Modifier.testTag("browser_home_button"),
                        ) {
                            Icon(Icons.Default.Home, contentDescription = "Exness home")
                        }
                        IconButton(
                            onClick = { viewModel.webController.zoomOut() },
                            modifier = Modifier.testTag("browser_zoom_out_button"),
                        ) {
                            Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out")
                        }
                        Text(
                            text = "${browserState.zoomLevel}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 2.dp),
                        )
                        IconButton(
                            onClick = { viewModel.webController.zoomIn() },
                            modifier = Modifier.testTag("browser_zoom_in_button"),
                        ) {
                            Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in")
                        }
                        IconButton(
                            onClick = { viewModel.webController.scrollBy(-520, "Scrolled up") },
                            modifier = Modifier.testTag("browser_scroll_up_button"),
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Scroll up")
                        }
                        IconButton(
                            onClick = { viewModel.webController.scrollBy(520, "Scrolled down") },
                            modifier = Modifier.testTag("browser_scroll_down_button"),
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Scroll down")
                        }
                        IconButton(
                            onClick = { viewModel.webController.toggleDesktopMode() },
                            modifier = Modifier.testTag("browser_desktop_toggle"),
                        ) {
                            Icon(
                                imageVector = if (browserState.desktopMode) Icons.Default.DesktopWindows else Icons.Default.Smartphone,
                                contentDescription = "Toggle desktop or mobile view",
                                tint = if (browserState.desktopMode) CyanPulse else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                // Live spoken thought / hands-free listening ticker (tap to open Chat Panel & media player)
                Surface(
                    color = when {
                        voiceFeedbackError != null -> AmberContainer.copy(alpha = 0.7f)
                        isSpeaking -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainer
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        when {
                            isSpeaking -> EmeraldBull.copy(alpha = 0.6f)
                            isAlwaysListening && isListening -> CyanPulse.copy(alpha = 0.45f)
                            else -> MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clickable {
                            if (!voiceAvailable && voiceFeedbackError == null && !isSpeaking) {
                                launchSystemVoicePrompt()
                            } else {
                                showCopilotSheet = true
                            }
                        }
                        .testTag("live_thought_ticker"),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = when {
                                    isSpeaking -> Icons.AutoMirrored.Filled.VolumeUp
                                    isAlwaysListening && (partialTranscript.isNotBlank() || audioLevel > 0.15f) -> Icons.Default.Mic
                                    else -> Icons.Default.Psychology
                                },
                                contentDescription = "Tron live voice status",
                                tint = when {
                                    isSpeaking -> EmeraldBull
                                    isAlwaysListening && (partialTranscript.isNotBlank() || audioLevel > 0.15f) -> CyanPulse
                                    isAlwaysListening -> EmeraldBull
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = when {
                                    isAlwaysListening && partialTranscript.isNotBlank() -> "\"$partialTranscript\""
                                    voiceFeedbackError != null -> voiceFeedbackError.orEmpty()
                                    isSpeaking -> latestLiveThought
                                    isAlwaysListening && (
                                        !voiceAvailable ||
                                            voiceStatus.startsWith("Hearing") ||
                                            voiceStatus.startsWith("Thinking") ||
                                            voiceStatus.startsWith("Heard:") ||
                                            voiceStatus.startsWith("Mic ") ||
                                            voiceStatus.startsWith("Tap mic") ||
                                            voiceStatus.startsWith("Voice waiting")
                                        ) -> voiceStatus
                                    else -> latestLiveThought
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (activeYouTubeUrl != null) {
                                Text(
                                    text = if (activeMediaKind == "SONG") "SONG ON" else "VIDEO ON",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = AmberTarget,
                                )
                            } else if (isAlwaysListening && !voiceAvailable) {
                                Text(
                                    text = "VOICE POPUP",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = AmberTarget,
                                )
                            } else if (isAlwaysListening) {
                                Text(
                                    text = if (isListening && audioLevel > 0.18f) "HEARING" else "MIC ON",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (isListening && audioLevel > 0.18f) CyanPulse else EmeraldBull,
                                )
                            }
                        }
                        if (isAlwaysListening && !isSpeaking && voiceAvailable) {
                            LinearProgressIndicator(
                                progress = { audioLevel.coerceIn(0f, 1f) },
                                color = if (audioLevel > 0.18f) CyanPulse else EmeraldBull.copy(alpha = 0.65f),
                                trackColor = Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .testTag("mic_audio_level_bar"),
                            )
                        }
                    }
                }

                // AI Action Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = {
                            viewModel.analyzeCurrentPage()
                            onOpenAnalystTab()
                        },
                        enabled = analysisState !is AnalysisUiState.Scanning,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPulse,
                            contentColor = Color(0xFF001F26),
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("analyze_page_button"),
                    ) {
                        if (analysisState is AnalysisUiState.Scanning) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = Color(0xFF001F26),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Scanning...")
                        } else {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.scan_and_analyze))
                        }
                    }

                    FilledTonalIconButton(
                        onClick = {
                            viewModel.refreshLiveTerminal()
                            showTradeDeckSheet = true
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("open_trade_deck_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.CandlestickChart,
                            contentDescription = "Open live order execution deck",
                            tint = if (instantArmed) AmberTarget else EmeraldBull,
                        )
                    }

                    FilledTonalIconButton(
                        onClick = {
                            viewModel.scanElementsOnly()
                            showElementsSheet = true
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("scan_controls_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.TouchApp,
                            contentDescription = "Inspect and click page buttons",
                            tint = CyanPulse,
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = {
                                    if (isAlwaysListening && !voiceAvailable) {
                                        launchSystemVoicePrompt()
                                    } else if (isAlwaysListening) {
                                        viewModel.toggleAlwaysListening()
                                    } else {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.RECORD_AUDIO,
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            viewModel.toggleAlwaysListening()
                                            activateAlwaysOn()
                                            viewModel.restartVoiceListeningNow()
                                        } else {
                                            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    }
                                },
                                onLongClick = { launchSystemVoicePrompt() },
                            )
                            .testTag("voice_mic_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isAlwaysListening) Icons.Default.Mic else Icons.Default.MicOff,
                                contentDescription = if (isAlwaysListening) {
                                    "Always-on mic is ON — tap to switch off or hold for system voice"
                                } else {
                                    "Mic is OFF — tap to switch on or hold for system voice"
                                },
                                tint = when {
                                    !voiceAvailable && isAlwaysListening -> AmberTarget
                                    isAlwaysListening -> EmeraldBull
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }

                    FilledTonalIconButton(
                        onClick = { showCopilotSheet = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("open_copilot_chat_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Chat,
                            contentDescription = "Open Tron AI Copilot chat",
                            tint = CyanPulse,
                        )
                    }
                }
            }
        }
    }

    if (showTradeDeckSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showTradeDeckSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            LiveTradeDeckSheetContent(
                liveSnapshot = liveTerminal,
                lastAnalysis = lastAnalysis,
                isExecuting = isExecuting,
                instantArmed = instantArmed,
                maxLotCap = maxLotCap,
                onRefreshLive = { viewModel.refreshLiveTerminal() },
                onToggleArmed = { viewModel.setInstantExecutionArmed(it) },
                onReady = { side, lots, sl, tp ->
                    viewModel.readyLiveOrder(side, lots, sl, tp)
                    showTradeDeckSheet = false
                },
                onPlace = { side, lots, sl, tp, strategy ->
                    viewModel.requestPlaceLiveOrder(side, lots, sl, tp, strategy)
                    showTradeDeckSheet = false
                },
                onCloseOne = { sym ->
                    viewModel.requestCloseLiveOrder(symbolFilter = sym, closeAll = false)
                    showTradeDeckSheet = false
                },
                onCloseAll = {
                    viewModel.requestCloseLiveOrder(symbolFilter = null, closeAll = true)
                    showTradeDeckSheet = false
                },
            )
        }
    }

    if (showElementsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showElementsSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            DomElementsSheetContent(
                elements = browserState.lastElements,
                onRescan = { viewModel.scanElementsOnly() },
                onElementClick = { element ->
                    showElementsSheet = false
                    viewModel.requestDomElementClick(element)
                },
            )
        }
    }

    if (showCopilotSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCopilotSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            ChatPanelWithYouTube(
                messages = chatMessages,
                isStreaming = isStreaming,
                isSpeaking = isSpeaking,
                isMuted = isMuted,
                isAlwaysListening = isAlwaysListening,
                isContinuousThinking = isContinuousThinking,
                bossOutEnabled = session.bossOutEnabled,
                voiceName = activeVoiceName,
                activeYouTubeUrl = activeYouTubeUrl,
                activeYouTubeTitle = activeYouTubeTitle,
                activeMediaKind = activeMediaKind,
                autoPlayFirstTrigger = autoPlayFirstTrigger,
                onToggleMute = { viewModel.toggleVoiceMute() },
                onToggleContinuousThinking = { viewModel.toggleContinuousThinking() },
                onOpenYouTube = { query, isSong -> viewModel.openYouTubeInChat(query, isSong) },
                onConnectYouTube = { viewModel.openYouTubeSignIn() },
                onCloseYouTube = { viewModel.closeYouTubeInChat() },
                onFetchImages = { query -> viewModel.fetchImagesIntoChat(query) },
                onSend = { viewModel.sendCopilotPrompt(it, fromVoice = false) },
            )
        }
    }
}

@Composable
private fun DomElementsSheetContent(
    elements: List<DomElement>,
    onRescan: () -> Unit,
    onElementClick: (DomElement) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Clickable Page Controls",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = "Sensitive trading buttons ask for confirmation before clicking.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRescan) {
                Icon(Icons.Default.Refresh, contentDescription = "Rescan controls", tint = CyanPulse)
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (elements.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "No clickable elements found yet. Wait for Exness to finish loading, then tap refresh.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                modifier = Modifier.height(340.dp),
            ) {
                items(elements, key = { it.index }) { el ->
                    Surface(
                        color = if (el.isSensitive) AmberContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (el.isSensitive) AmberTarget.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onElementClick(el) },
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = "#${el.index}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanPulse,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = el.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "<${el.tag}> • ${el.role}${if (el.isSensitive) " • Confirm required" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (el.isSensitive) AmberTarget else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = if (el.isSensitive) Icons.Default.Warning else Icons.Default.TouchApp,
                                contentDescription = null,
                                tint = if (el.isSensitive) AmberTarget else CyanPulse,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
