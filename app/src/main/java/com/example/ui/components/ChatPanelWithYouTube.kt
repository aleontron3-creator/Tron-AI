package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ai.ChatMessage
import com.example.media.FetchedImage
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberTarget
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.EmeraldContainer
import java.util.Locale

private val ALLOWED_YT_HOSTS = listOf(
    "youtube.com",
    "youtu.be",
    "youtube-nocookie.com",
    "accounts.google.com",
    "accounts.youtube.com",
    "myaccount.google.com",
    "consent.google.com",
    "consent.youtube.com",
    "apis.google.com",
    "gstatic.com",
    "googleusercontent.com",
)

private val AUTO_OPEN_FIRST_RESULT_JS = """
    (function() {
      if (window.__tronAutoOpenedUrl === location.href) return;
      if (location.href.indexOf('/results?') === -1) return;
      var attempts = 0;
      function tryPick() {
        attempts++;
        var links = document.querySelectorAll('a[href*="/watch?v="]');
        for (var i = 0; i < links.length; i++) {
          var href = links[i].getAttribute('href') || '';
          if (href.indexOf('/watch?v=') !== -1) {
            window.__tronAutoOpenedUrl = location.href;
            var full = href.indexOf('http') === 0 ? href : ('https://m.youtube.com' + href);
            location.href = full;
            return;
          }
        }
        if (attempts < 8) {
          setTimeout(tryPick, 450);
        }
      }
      setTimeout(tryPick, 650);
    })();
""".trimIndent()

private fun isAllowedYouTubeUrl(url: String): Boolean {
    val lower = url.lowercase(Locale.US)
    if (!lower.startsWith("https://")) return false
    val host = lower.removePrefix("https://").substringBefore("/").substringBefore("?").substringBefore(":")
    return ALLOWED_YT_HOSTS.any { allowed -> host == allowed || host.endsWith(".$allowed") }
}

@Composable
fun ChatPanelWithYouTube(
    messages: List<ChatMessage>,
    isStreaming: Boolean,
    isSpeaking: Boolean,
    isMuted: Boolean,
    isAlwaysListening: Boolean,
    isContinuousThinking: Boolean,
    bossOutEnabled: Boolean,
    voiceName: String,
    activeYouTubeUrl: String?,
    activeYouTubeTitle: String?,
    activeMediaKind: String,
    autoPlayFirstTrigger: Long,
    onToggleMute: () -> Unit,
    onToggleContinuousThinking: () -> Unit,
    onOpenYouTube: (String, Boolean) -> Unit,
    onConnectYouTube: () -> Unit,
    onCloseYouTube: () -> Unit,
    onFetchImages: (String) -> Unit,
    onSend: (String) -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val quickPrompts = remember {
        listOf(
            "Connect YouTube",
            "Ready Buy 0.01",
            "Close Order",
            "Play Chill Song",
            "Show Gold Photo",
            "Analyze Chart",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TronAvatarImage(size = 36.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Tron AI Copilot",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(if (bossOutEnabled) "Boss Out" else "Protected")
                        append(" • ")
                        append(voiceName)
                        append(" • ")
                        append(if (isAlwaysListening) "Mic ON" else "Mic OFF")
                        append(if (isSpeaking) " • Speaking" else "")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (bossOutEnabled) AmberTarget else EmeraldBull,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FilledTonalIconButton(
                onClick = onToggleContinuousThinking,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("toggle_continuous_thinking_button"),
            ) {
                Icon(
                    imageVector = Icons.Default.Psychology,
                    contentDescription = if (isContinuousThinking) "Pause spontaneous companion" else "Resume spontaneous companion",
                    tint = if (isContinuousThinking) CyanPulse else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            FilledTonalIconButton(
                onClick = onToggleMute,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("toggle_voice_mute_button"),
            ) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = if (isMuted) "Unmute Tron voice" else "Mute Tron voice",
                    tint = if (isMuted) AmberTarget else EmeraldBull,
                )
            }
        }

        // Isolated auto-fetched media player (YouTube videos & songs never affect Exness WebView)
        if (!activeYouTubeUrl.isNullOrBlank()) {
            IsolatedYouTubeMiniPlayer(
                url = activeYouTubeUrl,
                title = activeYouTubeTitle ?: "Media Stream",
                mediaKind = activeMediaKind,
                autoPlayTrigger = autoPlayFirstTrigger,
                onSignInClick = onConnectYouTube,
                onClose = onCloseYouTube,
            )
        }

        // Text transcript with inline auto-fetched images, videos, songs, and command badges
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(if (activeYouTubeUrl != null) 210.dp else 300.dp),
        ) {
            items(messages, key = { it.id }) { msg ->
                ChatBubbleItem(
                    message = msg,
                    onPlayVideo = { q -> onOpenYouTube(q, false) },
                    onPlaySong = { q -> onOpenYouTube(q, true) },
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            quickPrompts.forEach { chipText ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .clickable(enabled = !isStreaming) {
                            when (chipText) {
                                "Connect YouTube" -> onConnectYouTube()
                                "Play Chill Song" -> onOpenYouTube("chill lofi focus trading beats", true)
                                "Show Gold Photo" -> onFetchImages("gold bullion bars finance")
                                else -> onSend(chipText)
                            }
                        }
                        .testTag("quick_prompt_${chipText.lowercase(Locale.US).replace(" ", "_")}"),
                ) {
                    Text(
                        text = chipText,
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanPulse,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }

        // Text-only input inside chat panel
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Ask for buy/sell, song, image, or video...") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("copilot_chat_input"),
            )
            FilledTonalIconButton(
                onClick = {
                    val toSend = draft
                    draft = ""
                    onSend(toSend)
                },
                enabled = !isStreaming && draft.isNotBlank(),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("copilot_send_button"),
            ) {
                if (isStreaming) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send text command",
                        tint = CyanPulse,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleItem(
    message: ChatMessage,
    onPlayVideo: (String) -> Unit,
    onPlaySong: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = if (message.isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(
                1.dp,
                if (message.isUser) CyanPulse.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier.padding(
                start = if (message.isUser) 40.dp else 0.dp,
                end = if (message.isUser) 0.dp else 20.dp,
            ),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (message.isUser && message.isFromVoice) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Voice command",
                            tint = CyanPulse,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Hands-free voice",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanPulse,
                        )
                    }
                }

                if (!message.isUser && (!message.category.isNullOrBlank() || !message.commandBadge.isNullOrBlank())) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        message.category?.takeIf { it.isNotBlank() }?.let { cat ->
                            val (bg, fg) = when (cat.uppercase(Locale.US)) {
                                "ENTRY" -> EmeraldContainer to EmeraldBull
                                "EXIT" -> AmberContainer to AmberTarget
                                "STORY", "YOUTUBE", "MUSIC", "IMAGE", "CHAT" -> CyanContainer to CyanPulse
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh to CyanPulse
                            }
                            Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    text = cat.uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = fg,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        message.commandBadge?.takeIf { it.isNotBlank() }?.let { badge ->
                            Surface(
                                color = EmeraldContainer,
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Icon(
                                        imageVector = if (badge.startsWith("CONFIRM")) Icons.Default.Bolt else Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = EmeraldBull,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = EmeraldBull,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                // Inline auto-fetched images
                if (!message.isUser && message.mediaImages.isNotEmpty()) {
                    InlineFetchedImageRow(images = message.mediaImages)
                }

                // Auto-fetched video replay chip
                if (!message.isUser && !message.youtubeQuery.isNullOrBlank()) {
                    MediaReplayChip(
                        label = "Play Video: ${message.youtubeQuery}",
                        isSong = false,
                        onClick = { onPlayVideo(message.youtubeQuery) },
                    )
                }

                // Auto-fetched song replay chip
                if (!message.isUser && !message.musicQuery.isNullOrBlank()) {
                    MediaReplayChip(
                        label = "Play Song: ${message.musicQuery}",
                        isSong = true,
                        onClick = { onPlaySong(message.musicQuery) },
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineFetchedImageRow(images: List<FetchedImage>) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        images.forEach { img ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CyanPulse.copy(alpha = 0.25f)),
                modifier = Modifier.width(168.dp),
            ) {
                Column {
                    val req = remember(img.imageUrl) {
                        ImageRequest.Builder(context)
                            .data(img.imageUrl)
                            .addHeader("User-Agent", "TronAI-Android/1.0")
                            .crossfade(true)
                            .build()
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = img.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)),
                    )
                    Text(
                        text = img.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaReplayChip(
    label: String,
    isSong: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (isSong) AmberContainer else CyanContainer,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            if (isSong) AmberTarget.copy(alpha = 0.45f) else CyanPulse.copy(alpha = 0.45f),
        ),
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(if (isSong) "play_song_in_chat_button" else "watch_youtube_in_chat_button"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Icon(
                imageVector = if (isSong) Icons.Default.MusicNote else Icons.Default.PlayCircle,
                contentDescription = label,
                tint = if (isSong) AmberTarget else CyanPulse,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (isSong) AmberTarget else CyanPulse,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun IsolatedYouTubeMiniPlayer(
    url: String,
    title: String,
    mediaKind: String,
    autoPlayTrigger: Long,
    onSignInClick: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var ytWebView by remember { mutableStateOf<WebView?>(null) }
    var currentLoadedUrl by remember(url) { mutableStateOf(url) }
    var canGoBack by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { CookieManager.getInstance().flush() }
            ytWebView?.stopLoading()
            ytWebView?.loadUrl("about:blank")
            ytWebView?.destroy()
            ytWebView = null
        }
    }

    LaunchedEffect(url, autoPlayTrigger) {
        val view = ytWebView
        if (view != null && isAllowedYouTubeUrl(url)) {
            currentLoadedUrl = url
            view.loadUrl(url)
        }
    }

    val isSignInMode = mediaKind == "SIGNIN" || currentLoadedUrl.contains("accounts.google.com") || currentLoadedUrl.contains("accounts.youtube.com")

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (mediaKind == "SONG" || isSignInMode) AmberTarget.copy(alpha = 0.5f) else CyanPulse.copy(alpha = 0.45f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chat_youtube_mini_player"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(start = 4.dp),
            ) {
                if (canGoBack) {
                    IconButton(
                        onClick = { ytWebView?.goBack() },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = CyanPulse,
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = when {
                            isSignInMode -> Icons.Default.AccountCircle
                            mediaKind == "SONG" -> Icons.Default.MusicNote
                            else -> Icons.Default.SmartDisplay
                        },
                        contentDescription = "YouTube media",
                        tint = AmberTarget,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = when {
                        isSignInMode -> "YouTube Sign-In"
                        mediaKind == "SONG" -> "Song: $title"
                        else -> "Video: $title"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!isSignInMode) {
                    IconButton(
                        onClick = onSignInClick,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("youtube_signin_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountCircle,
                            contentDescription = "Sign in to YouTube",
                            tint = AmberTarget,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        runCatching {
                            val openIntent = Intent(Intent.ACTION_VIEW, Uri.parse(currentLoadedUrl))
                            context.startActivity(openIntent)
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("youtube_open_external_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open in YouTube app or browser",
                        tint = CyanPulse,
                    )
                }
                IconButton(
                    onClick = { ytWebView?.reload() },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reload player",
                        tint = CyanPulse,
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("close_youtube_player_button"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close media player",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isSignInMode) 280.dp else 210.dp),
            ) {
                AndroidView(
                    factory = {
                        WebView(context).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            val cookies = CookieManager.getInstance()
                            cookies.setAcceptCookie(true)
                            cookies.setAcceptThirdPartyCookies(this, true)

                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            // Remove "; wv" marker so Google/YouTube sees standard mobile Chrome.
                            val cleanUa = settings.userAgentString
                                ?.replace("; wv", "")
                                ?.replace(Regex("Version/\\d+\\.\\d+\\s+"), "")
                            if (!cleanUa.isNullOrBlank()) {
                                settings.userAgentString = cleanUa
                            }
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val dest = request?.url?.toString() ?: return true
                                    return if (!request.isForMainFrame) {
                                        false
                                    } else {
                                        !isAllowedYouTubeUrl(dest)
                                    }
                                }

                                override fun onPageFinished(view: WebView?, pageUrl: String?) {
                                    canGoBack = view?.canGoBack() == true
                                    if (!pageUrl.isNullOrBlank()) {
                                        currentLoadedUrl = pageUrl
                                    }
                                    runCatching { CookieManager.getInstance().flush() }
                                    // Auto-open the first matching video/song only on search result pages
                                    if (pageUrl != null && pageUrl.contains("m.youtube.com/results")) {
                                        view?.evaluateJavascript(AUTO_OPEN_FIRST_RESULT_JS, null)
                                    }
                                }

                                override fun onReceivedSslError(
                                    view: WebView?,
                                    handler: SslErrorHandler?,
                                    error: SslError?,
                                ) {
                                    handler?.cancel()
                                }
                            }
                            loadUrl(url)
                            ytWebView = this
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
