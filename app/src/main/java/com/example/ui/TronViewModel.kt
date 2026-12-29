package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ChatMessage
import com.example.ai.CopilotCommandResponse
import com.example.ai.StrategyDraft
import com.example.ai.SuggestedBrowserAction
import com.example.ai.TradeAnalysisResult
import com.example.ai.TronAiEngine
import com.example.media.FetchedImage
import com.example.media.MediaFetcher
import com.example.voice.TronVoiceManager
import com.example.browser.DomElement
import com.example.browser.ExnessWebController
import com.example.data.ActionLogEntity
import com.example.data.ChatHistoryEntity
import com.example.data.StrategyEntity
import com.example.data.TrackedOrderEntity
import com.example.data.TradeReportEntity
import com.example.data.TronDatabase
import com.example.data.TronRepository
import org.json.JSONArray
import org.json.JSONObject
import com.example.domain.PnlCalculator
import com.example.domain.SessionState
import com.example.domain.TradingPlanPreset
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "TronViewModel"

sealed interface AnalysisUiState {
    data object Idle : AnalysisUiState
    data object Scanning : AnalysisUiState
    data class Success(val result: TradeAnalysisResult) : AnalysisUiState
    data class Error(val message: String) : AnalysisUiState
}

sealed interface StrategyUiState {
    data object Idle : StrategyUiState
    data object Loading : StrategyUiState
    data class Ready(val draft: StrategyDraft) : StrategyUiState
    data class Error(val message: String) : StrategyUiState
}

data class PendingConfirmationAction(
    val title: String,
    val description: String,
    val elementIndex: Int? = null,
    val targetUrl: String? = null,
    val actionType: String = "CLICK_INDEX",
    val onCustomConfirm: (() -> Unit)? = null,
)

class TronViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("tron_session_prefs", Context.MODE_PRIVATE)
    private val db = TronDatabase.getInstance(application)
    private val repository = TronRepository(
        reportDao = db.tradeReportDao(),
        orderDao = db.trackedOrderDao(),
        strategyDao = db.strategyDao(),
        chatHistoryDao = db.chatHistoryDao(),
        actionLogDao = db.actionLogDao(),
    )
    private val aiEngine = TronAiEngine()
    private val voiceManager = TronVoiceManager(application.applicationContext)

    val isSpeaking: StateFlow<Boolean> = voiceManager.isSpeaking
    val isMuted: StateFlow<Boolean> = voiceManager.isMuted
    val isAlwaysListening: StateFlow<Boolean> = voiceManager.isAlwaysListening
    val isListening: StateFlow<Boolean> = voiceManager.isListening
    val audioLevel: StateFlow<Float> = voiceManager.audioLevel
    val partialTranscript: StateFlow<String> = voiceManager.partialTranscript
    val voiceAvailable: StateFlow<Boolean> = voiceManager.voiceAvailable
    val activeVoiceName: StateFlow<String> = voiceManager.activeVoiceName
    val voiceStatus: StateFlow<String> = voiceManager.voiceStatus

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    val webController = ExnessWebController(
        onBlockedExternalUrl = { host ->
            _toastMessage.value = "Blocked external host ($host). Exness-only lock active."
        },
        onUrlPersisted = { safeUrl ->
            prefs.edit().putString("last_exness_url", safeUrl).apply()
        },
    )

    val reports: StateFlow<List<TradeReportEntity>> = repository.reports.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val orders: StateFlow<List<TrackedOrderEntity>> = repository.orders.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val strategies: StateFlow<List<StrategyEntity>> = repository.strategies.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    val persistedActionLogs: StateFlow<List<ActionLogEntity>> = repository.actionLogs.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList(),
    )

    private val _analysisState = MutableStateFlow<AnalysisUiState>(AnalysisUiState.Idle)
    val analysisState: StateFlow<AnalysisUiState> = _analysisState.asStateFlow()

    private val _lastAnalysis = MutableStateFlow<TradeAnalysisResult?>(null)
    val lastAnalysis: StateFlow<TradeAnalysisResult?> = _lastAnalysis.asStateFlow()

    private val _strategyState = MutableStateFlow<StrategyUiState>(StrategyUiState.Idle)
    val strategyState: StateFlow<StrategyUiState> = _strategyState.asStateFlow()

    private val defaultWelcomeMessage = ChatMessage(
        id = "welcome",
        isUser = false,
        text = "Hey Boss, I'm Tron AI (David voice). I remember all our conversations and trades, keep your Exness login active, and stand ready to execute or close orders on your command.",
        category = "CHAT",
    )

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(listOf(defaultWelcomeMessage))
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isChatStreaming = MutableStateFlow(false)
    val isChatStreaming: StateFlow<Boolean> = _isChatStreaming.asStateFlow()

    private val _actionLog = MutableStateFlow<List<String>>(emptyList())
    val actionLog: StateFlow<List<String>> = _actionLog.asStateFlow()

    init {
        // Restore last Exness URL so the user returns right to their logged-in terminal
        prefs.getString("last_exness_url", null)?.takeIf { it.isNotBlank() }?.let { savedUrl ->
            webController.setInitialUrl(savedUrl)
        }
        // Restore saved preferences
        val savedMuted = prefs.getBoolean("voice_muted", false)
        if (savedMuted && !voiceManager.isMuted.value) {
            voiceManager.toggleMute()
        }
        val savedAlwaysMic = prefs.getBoolean("always_on_mic", true)
        voiceManager.setAlwaysListening(savedAlwaysMic)

        // Hydrate full persistent chat history from Room
        viewModelScope.launch {
            val saved = repository.getRecentChatHistory(limit = 300)
                .sortedBy { it.timestamp }
                .map { it.toChatMessage() }
            if (saved.isNotEmpty()) {
                _chatMessages.value = saved
                _latestLiveThought.value = saved.lastOrNull { !it.isUser }?.text
                    ?: "Welcome back, Boss. All history restored."
            } else {
                persistChatMessage(defaultWelcomeMessage)
            }
        }
    }

    private val _pendingConfirmation = MutableStateFlow<PendingConfirmationAction?>(null)
    val pendingConfirmation: StateFlow<PendingConfirmationAction?> = _pendingConfirmation.asStateFlow()

    private val _instantExecutionArmed = MutableStateFlow(false)
    val instantExecutionArmed: StateFlow<Boolean> = _instantExecutionArmed.asStateFlow()

    private val _maxLotCap = MutableStateFlow(0.50)
    val maxLotCap: StateFlow<Double> = _maxLotCap.asStateFlow()

    private val _isExecutingOrder = MutableStateFlow(false)
    val isExecutingOrder: StateFlow<Boolean> = _isExecutingOrder.asStateFlow()

    private val _sessionState = MutableStateFlow(SessionState())
    val sessionState: StateFlow<SessionState> = _sessionState.asStateFlow()

    private val _isContinuousThinking = MutableStateFlow(prefs.getBoolean("continuous_thinking", true))
    val isContinuousThinking: StateFlow<Boolean> = _isContinuousThinking.asStateFlow()

    private val _latestLiveThought = MutableStateFlow("Standing by for Exness to load, Boss...")
    val latestLiveThought: StateFlow<String> = _latestLiveThought.asStateFlow()

    private val _activeYouTubeUrl = MutableStateFlow<String?>(null)
    val activeYouTubeUrl: StateFlow<String?> = _activeYouTubeUrl.asStateFlow()

    private val _activeYouTubeTitle = MutableStateFlow<String?>(null)
    val activeYouTubeTitle: StateFlow<String?> = _activeYouTubeTitle.asStateFlow()

    private val _activeMediaKind = MutableStateFlow("VIDEO") // "VIDEO" or "SONG"
    val activeMediaKind: StateFlow<String> = _activeMediaKind.asStateFlow()

    private val _autoPlayFirstTrigger = MutableStateFlow(0L)
    val autoPlayFirstTrigger: StateFlow<Long> = _autoPlayFirstTrigger.asStateFlow()

    private var timerJob: Job? = null
    private var bossAutoCycleJob: Job? = null
    private var thinkingLoopJob: Job? = null
    private var hasGreetedExness = false
    private var thoughtPulseCounter = 0
    private var lastPulseCategory = ""

    fun onExnessPageOpened(url: String) {
        if (hasGreetedExness || !url.contains("exness", ignoreCase = true)) return
        hasGreetedExness = true
        val greeting = "Hey Boss, Exness is live. I'm listening hands-free and wired straight to your terminal to ready, place, or close orders. Relax—I'll keep talking you through the chart and pulling up media while we wait for clean setups."
        _latestLiveThought.value = greeting
        appendAssistantMessage(
            text = greeting,
            commandBadge = "ALWAYS-ON READY",
            category = "CHAT",
        )
        voiceManager.speak(greeting, flush = true)
        logAction("Voice greeting spoken on Exness load")
        if (_isContinuousThinking.value) {
            startContinuousThinkingLoop()
        }
    }

    fun configureAlwaysOnVoice(
        permissionGranted: Boolean,
        onFatalError: (String) -> Unit,
    ) {
        voiceManager.configureAlwaysOn(
            permissionGranted = permissionGranted,
            onFinalCommand = { spokenText ->
                sendCopilotPrompt(spokenText, fromVoice = true)
            },
            onFatalError = { err ->
                onFatalError(err)
            },
        )
    }

    fun toggleAlwaysListening() {
        val next = !voiceManager.isAlwaysListening.value
        voiceManager.setAlwaysListening(next)
        prefs.edit().putBoolean("always_on_mic", next).apply()
        _toastMessage.value = if (next) "Always-on mic ON" else "Mic switched OFF"
        logAction(if (next) "Always-on mic enabled" else "Mic switched off by user")
    }

    fun setAlwaysListening(enabled: Boolean) {
        voiceManager.setAlwaysListening(enabled)
        prefs.edit().putBoolean("always_on_mic", enabled).apply()
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        voiceManager.onForegroundChanged(inForeground)
    }

    fun restartVoiceListeningNow() {
        voiceManager.forceRestartListeningNow()
    }

    fun toggleVoiceMute() {
        val muted = voiceManager.toggleMute()
        prefs.edit().putBoolean("voice_muted", muted).apply()
        _toastMessage.value = if (muted) "David voice muted" else "David voice unmuted"
    }

    fun toggleContinuousThinking() {
        val next = !_isContinuousThinking.value
        _isContinuousThinking.value = next
        prefs.edit().putBoolean("continuous_thinking", next).apply()
        if (next) {
            _toastMessage.value = "Spontaneous companion ON"
            startContinuousThinkingLoop()
        } else {
            thinkingLoopJob?.cancel()
            thinkingLoopJob = null
            _toastMessage.value = "Spontaneous companion paused"
        }
    }

    fun openYouTubeInChat(query: String, isSong: Boolean = false) {
        val clean = query.trim().ifBlank {
            if (isSong) "chill lofi focus beats" else "forex price action trading psychology"
        }
        val searchSuffix = if (isSong && !clean.contains("song", ignoreCase = true) && !clean.contains("music", ignoreCase = true) && !clean.contains("audio", ignoreCase = true)) {
            "$clean official audio"
        } else {
            clean
        }
        val url = "https://m.youtube.com/results?search_query=${Uri.encode(searchSuffix)}"
        _activeMediaKind.value = if (isSong) "SONG" else "VIDEO"
        _activeYouTubeTitle.value = clean
        _activeYouTubeUrl.value = url
        _autoPlayFirstTrigger.value = System.currentTimeMillis()
        logAction(if (isSong) "Auto-fetched song: $clean" else "Auto-fetched video: $clean")
    }

    fun openYouTubeSignIn() {
        val signInUrl = "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fm.youtube.com%2F"
        _activeMediaKind.value = "SIGNIN"
        _activeYouTubeTitle.value = "Connect YouTube Account"
        _activeYouTubeUrl.value = signInUrl
        _autoPlayFirstTrigger.value = System.currentTimeMillis()
        logAction("Opened YouTube account sign-in")
    }

    fun closeYouTubeInChat() {
        _activeYouTubeUrl.value = null
        _activeYouTubeTitle.value = null
    }

    fun fetchImagesIntoChat(query: String, introText: String? = null) {
        val clean = query.trim().ifBlank { "gold bullion finance trading" }
        viewModelScope.launch {
            val images = MediaFetcher.searchImages(clean, maxResults = 3)
            if (images.isNotEmpty()) {
                appendAssistantMessage(
                    text = introText ?: "Pulled up a few visuals for \"$clean\", Boss.",
                    commandBadge = "IMAGE FETCHED",
                    mediaImages = images,
                    category = "IMAGE",
                )
                logAction("Auto-fetched ${images.size} images: $clean")
            } else if (introText != null) {
                appendAssistantMessage(
                    text = introText,
                    category = "IMAGE",
                )
            }
        }
    }

    private fun startContinuousThinkingLoop() {
        thinkingLoopJob?.cancel()
        thinkingLoopJob = viewModelScope.launch {
            // Speak the first spontaneous thought soon after Exness opens
            delay(Random.nextLong(9_000L, 15_000L))
            val pool = listOf("CHAT", "GRAPH", "ENTRY", "STORY", "EXIT", "IMAGE", "MUSIC", "YOUTUBE")
            while (_isContinuousThinking.value) {
                try {
                    val candidates = pool.filter { it != lastPulseCategory }
                    val picked = candidates.random()
                    lastPulseCategory = picked

                    val contextSummary = buildCurrentPageContext()
                    val pulse = aiEngine.generateLiveThoughtPulse(
                        pageContextSummary = contextSummary,
                        lastAnalysis = _lastAnalysis.value,
                        forcedCategory = picked,
                        pulseIndex = thoughtPulseCounter++,
                    )

                    _latestLiveThought.value = pulse.thoughtText

                    when (picked) {
                        "IMAGE" -> {
                            val q = pulse.imageQuery ?: "gold bullion bars market"
                            val imgs = MediaFetcher.searchImages(q, maxResults = 3)
                            appendAssistantMessage(
                                text = pulse.thoughtText,
                                commandBadge = if (imgs.isNotEmpty()) "AUTO IMAGE" else null,
                                mediaImages = imgs,
                                category = "IMAGE",
                            )
                        }
                        "MUSIC" -> {
                            val q = pulse.musicQuery ?: "chill lofi beats focus music"
                            appendAssistantMessage(
                                text = pulse.thoughtText,
                                commandBadge = "AUTO SONG",
                                musicQuery = q,
                                category = "MUSIC",
                            )
                            openYouTubeInChat(q, isSong = true)
                        }
                        "YOUTUBE" -> {
                            val q = pulse.youtubeQuery ?: "forex gold price action setup"
                            appendAssistantMessage(
                                text = pulse.thoughtText,
                                commandBadge = "AUTO VIDEO",
                                youtubeQuery = q,
                                category = "YOUTUBE",
                            )
                            openYouTubeInChat(q, isSong = false)
                        }
                        else -> {
                            appendAssistantMessage(
                                text = pulse.thoughtText,
                                youtubeQuery = pulse.youtubeQuery,
                                musicQuery = pulse.musicQuery,
                                category = pulse.category,
                            )
                        }
                    }

                    // Speak spontaneously like a real friend (without cutting off active speech)
                    if (!voiceManager.isSpeaking.value) {
                        voiceManager.speak(pulse.thoughtText, flush = false)
                    }
                    logAction("Spontaneous [$picked]: ${pulse.thoughtText.take(60)}")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Spontaneous pulse skipped: ${e.message}")
                }
                // Randomized human-like gap between spontaneous thoughts (22–46s)
                delay(Random.nextLong(22_000L, 46_000L))
            }
        }
    }

    private fun appendAssistantMessage(
        text: String,
        commandBadge: String? = null,
        youtubeQuery: String? = null,
        musicQuery: String? = null,
        mediaImages: List<FetchedImage> = emptyList(),
        category: String? = null,
    ) {
        val msg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = false,
            text = text,
            commandBadge = commandBadge,
            youtubeQuery = youtubeQuery,
            musicQuery = musicQuery,
            mediaImages = mediaImages,
            category = category,
        )
        _chatMessages.value = _chatMessages.value + msg
        persistChatMessage(msg)
    }

    private fun persistChatMessage(msg: ChatMessage) {
        viewModelScope.launch {
            runCatching {
                val imgJson = if (msg.mediaImages.isEmpty()) {
                    null
                } else {
                    JSONArray().apply {
                        msg.mediaImages.forEach { img ->
                            put(
                                JSONObject().apply {
                                    put("title", img.title)
                                    put("imageUrl", img.imageUrl)
                                    put("sourcePageUrl", img.sourcePageUrl)
                                },
                            )
                        }
                    }.toString()
                }
                repository.saveChatMessage(
                    ChatHistoryEntity(
                        id = msg.id,
                        isUser = msg.isUser,
                        text = msg.text,
                        commandBadge = msg.commandBadge,
                        youtubeQuery = msg.youtubeQuery,
                        musicQuery = msg.musicQuery,
                        mediaImagesJson = imgJson,
                        isFromVoice = msg.isFromVoice,
                        category = msg.category,
                        timestamp = msg.timestamp,
                    ),
                )
            }
        }
    }

    private fun ChatHistoryEntity.toChatMessage(): ChatMessage {
        val parsedImages = buildList {
            if (!mediaImagesJson.isNullOrBlank()) {
                runCatching {
                    val arr = JSONArray(mediaImagesJson)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val url = obj.optString("imageUrl")
                        if (url.startsWith("https://")) {
                            add(
                                FetchedImage(
                                    title = obj.optString("title"),
                                    imageUrl = url,
                                    sourcePageUrl = obj.optString("sourcePageUrl", url),
                                ),
                            )
                        }
                    }
                }
            }
        }
        return ChatMessage(
            id = id,
            isUser = isUser,
            text = text,
            timestamp = timestamp,
            commandBadge = commandBadge,
            youtubeQuery = youtubeQuery,
            musicQuery = musicQuery,
            mediaImages = parsedImages,
            isFromVoice = isFromVoice,
            category = category,
        )
    }

    fun clearAllChatHistory() {
        viewModelScope.launch {
            repository.clearChatHistory()
            _chatMessages.value = listOf(defaultWelcomeMessage)
            persistChatMessage(defaultWelcomeMessage)
            _toastMessage.value = "Chat history cleared."
        }
    }

    fun clearAllActionLogs() {
        viewModelScope.launch {
            repository.clearActionLogs()
            _actionLog.value = emptyList()
            _toastMessage.value = "Activity history cleared."
        }
    }

    private fun buildCurrentPageContext(): String {
        val bState = webController.state.value
        val live = webController.liveTerminal.value
        val recentTrades = orders.value.take(6)
        val recentReport = reports.value.firstOrNull()
        return buildString {
            appendLine("URL: ${bState.currentUrl}")
            appendLine("Page title: ${bState.pageTitle}")
            appendLine("Clickable controls scanned: ${bState.lastElements.size}")
            if (live.symbol.isNotBlank()) appendLine("Active symbol: ${live.symbol}")
            if (live.accountMode != "Unknown") appendLine("Account mode: ${live.accountMode}")
            if (live.sellPrice != null || live.buyPrice != null) {
                appendLine("Live prices: SELL=${live.sellPrice ?: "-"} / BUY=${live.buyPrice ?: "-"}")
            }
            if (live.closeButtonCount > 0) appendLine("Open close buttons visible: ${live.closeButtonCount}")
            _lastAnalysis.value?.let { a ->
                appendLine("Latest signal: ${a.symbolDetected} ${a.marketBias} (${a.confidenceScore}%), Entry=${a.entryZone}, SL=${a.stopLoss}, TP=${a.takeProfit}")
            }
            if (recentTrades.isNotEmpty()) {
                appendLine("Recent remembered trades (${orders.value.size} total):")
                recentTrades.forEach { o ->
                    appendLine("- ${o.status} ${o.side} ${o.lots} ${o.symbol} @ ${o.entryPrice} | PnL=${PnlCalculator.formatMoney(o.realizedPnl)}")
                }
            }
            if (recentReport != null) {
                appendLine("Latest saved report: ${recentReport.symbol} ${recentReport.bias} (${recentReport.confidence}%) - ${recentReport.chartPattern}")
            }
            appendLine("Total remembered chat messages: ${_chatMessages.value.size}")
        }
    }

    fun selectPlanPreset(preset: TradingPlanPreset) {
        _sessionState.value = _sessionState.value.copy(selectedPreset = preset)
        logAction("Plan selected: ${preset.label}")
    }

    fun updateCustomDuration(hours: Int, minutes: Int) {
        _sessionState.value = _sessionState.value.copy(
            selectedPreset = TradingPlanPreset.CUSTOM,
            customHours = hours.coerceIn(0, 168),
            customMinutes = minutes.coerceIn(0, 59),
        )
    }

    fun setCloseAllOnTimerEnd(enabled: Boolean) {
        _sessionState.value = _sessionState.value.copy(closeAllOnTimerEnd = enabled)
    }

    fun setAutoScanInterval(minutes: Int) {
        _sessionState.value = _sessionState.value.copy(autoScanIntervalMinutes = minutes)
        if (_sessionState.value.bossOutEnabled && _sessionState.value.isActive) {
            restartBossAutoCycleIfNeeded()
        }
    }

    fun setBossOutLotSize(lots: Double) {
        val clamped = lots.coerceIn(0.01, _maxLotCap.value)
        _sessionState.value = _sessionState.value.copy(bossOutLotSize = clamped)
    }

    fun setAutoPlaceConfidence(minConfidence: Int) {
        _sessionState.value = _sessionState.value.copy(
            autoPlaceThresholdConfidence = minConfidence.coerceIn(50, 99),
        )
    }

    fun startTradingSession(customStopAtMillis: Long? = null) {
        val now = System.currentTimeMillis()
        val current = _sessionState.value
        val stopAt = customStopAtMillis?.takeIf { it > now + 30_000L }
            ?: (now + current.effectiveDurationMillis)
        val remaining = (stopAt - now).coerceAtLeast(0L)

        _sessionState.value = current.copy(
            isActive = true,
            startedAtMillis = now,
            stopAtMillis = stopAt,
            remainingMillis = remaining,
            cyclesCompleted = 0,
            lastCycleMessage = "Session running until auto-stop timer reaches 00:00:00.",
        )
        startCountdownTicker()
        restartBossAutoCycleIfNeeded()
        logAction("Trading session started (${current.selectedPreset.label})")
        _toastMessage.value = "Session started (${current.selectedPreset.label}). Auto-stop armed."
    }

    fun stopTradingSession(reason: String = "Session stopped manually", triggerAutoClose: Boolean = false) {
        timerJob?.cancel()
        timerJob = null
        bossAutoCycleJob?.cancel()
        bossAutoCycleJob = null

        val shouldClose = triggerAutoClose && _sessionState.value.closeAllOnTimerEnd
        _sessionState.value = _sessionState.value.copy(
            isActive = false,
            remainingMillis = 0L,
            bossOutEnabled = false,
            lastCycleMessage = reason,
        )
        _instantExecutionArmed.value = false
        logAction(reason)
        _toastMessage.value = reason

        if (shouldClose) {
            executeCloseLiveNow(symbolFilter = null, closeAll = true, matchingLocalOrder = null)
        }
    }

    fun setBossOutMode(enabled: Boolean) {
        if (enabled) {
            _sessionState.value = _sessionState.value.copy(
                bossOutEnabled = true,
                lastCycleMessage = "Boss Out ON — Tron AI has full autonomous permission until turned off or timer ends.",
            )
            _instantExecutionArmed.value = true
            logAction("BOSS OUT MODE ACTIVATED (all commands auto-authorized)")
            _toastMessage.value = "Boss Out Mode ON — zero prompts until turned off."
            restartBossAutoCycleIfNeeded()
        } else {
            bossAutoCycleJob?.cancel()
            bossAutoCycleJob = null
            _sessionState.value = _sessionState.value.copy(
                bossOutEnabled = false,
                lastCycleMessage = "Boss Out OFF — Protected Confirm Mode restored.",
            )
            _instantExecutionArmed.value = false
            logAction("Boss Out Mode turned OFF")
            _toastMessage.value = "Boss Out OFF. Back to Protected Confirm Mode."
        }
    }

    fun activateKillSwitch() {
        stopTradingSession(reason = "KILL SWITCH: Boss Out & timer halted immediately.", triggerAutoClose = false)
    }

    private fun startCountdownTicker() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (_sessionState.value.isActive) {
                val left = _sessionState.value.stopAtMillis - System.currentTimeMillis()
                if (left <= 0L) {
                    stopTradingSession(
                        reason = "Trading plan timer ended — auto-stopped Tron AI.",
                        triggerAutoClose = true,
                    )
                    break
                }
                _sessionState.value = _sessionState.value.copy(remainingMillis = left)
                delay(1000L)
            }
        }
    }

    private fun restartBossAutoCycleIfNeeded() {
        bossAutoCycleJob?.cancel()
        val snap = _sessionState.value
        val intervalMin = snap.autoScanIntervalMinutes
        if (!snap.bossOutEnabled || intervalMin <= 0) return

        bossAutoCycleJob = viewModelScope.launch {
            while (_sessionState.value.bossOutEnabled) {
                runBossAutoCycleStep()
                val sleepMs = intervalMin * 60_000L
                delay(sleepMs)
            }
        }
    }

    private suspend fun runBossAutoCycleStep() {
        try {
            val snapshot = webController.capturePageSnapshot()
            val result = aiEngine.analyzeExnessPage(
                snapshot = snapshot,
                userGoal = "Boss Out autonomous cycle: read chart, find highest-probability entry/exit/SL/TP, and recommend exact clickable actions.",
            )
            _lastAnalysis.value = result
            _analysisState.value = AnalysisUiState.Success(result)

            val bias = result.marketBias.uppercase()
            val minConf = _sessionState.value.autoPlaceThresholdConfidence
            val cycles = _sessionState.value.cyclesCompleted + 1

            var actionSummary = "Cycle #$cycles: ${result.symbolDetected} $bias (${result.confidenceScore}%)"
            if ((bias == "BULLISH" || bias == "BEARISH") && result.confidenceScore >= minConf) {
                val side = if (bias == "BEARISH") "SELL" else "BUY"
                val sl = Regex("\\d+(?:,\\d{3})*(?:\\.\\d+)?").find(result.stopLoss)?.value?.replace(",", "")?.toDoubleOrNull()
                val tp = Regex("\\d+(?:,\\d{3})*(?:\\.\\d+)?").find(result.takeProfit)?.value?.replace(",", "")?.toDoubleOrNull()
                val lot = _sessionState.value.bossOutLotSize.coerceIn(0.01, _maxLotCap.value)
                val execRes = webController.placeLiveOrder(side, lot, sl, tp)
                actionSummary += " -> Auto $side $lot: ${execRes.message}"
            } else {
                // Execute safe non-destructive navigation/analysis steps if present
                val firstNav = result.suggestedActions.firstOrNull {
                    it.type in listOf("SCROLL_DOWN", "SCROLL_UP", "ZOOM_IN", "ZOOM_OUT", "NAVIGATE")
                }
                if (firstNav != null) {
                    handleSuggestedAction(firstNav)
                    actionSummary += " -> ${firstNav.label}"
                } else {
                    actionSummary += " -> Held (below ${minConf}% threshold)"
                }
            }

            _sessionState.value = _sessionState.value.copy(
                cyclesCompleted = cycles,
                lastCycleMessage = actionSummary,
            )
            logAction("BOSS: $actionSummary")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Boss Out cycle failed: ${e.message}")
            _sessionState.value = _sessionState.value.copy(
                lastCycleMessage = "Cycle error: ${e.localizedMessage ?: "Retry scheduled"}",
            )
        }
    }

    fun setInstantExecutionArmed(armed: Boolean) {
        _instantExecutionArmed.value = armed
        if (!armed && _sessionState.value.bossOutEnabled) {
            _sessionState.value = _sessionState.value.copy(bossOutEnabled = false)
            bossAutoCycleJob?.cancel()
            bossAutoCycleJob = null
        }
        logAction(if (armed) "Instant Execution ARMED (cap ${_maxLotCap.value} lots)" else "Protected Confirm Mode enabled")
        _toastMessage.value = if (armed) {
            "Instant Execution ARMED. Orders execute directly on Exness."
        } else {
            "Confirmation guard enabled before live trades."
        }
    }

    fun updateMaxLotCap(cap: Double) {
        _maxLotCap.value = cap.coerceIn(0.01, 50.0)
    }

    fun refreshLiveTerminal() {
        viewModelScope.launch {
            val snap = webController.readLiveTerminalState()
            val label = buildString {
                append(snap.symbol.ifBlank { "Terminal" })
                append(" • ${snap.accountMode}")
                if (snap.sellPrice != null && snap.buyPrice != null) {
                    append(" • ${snap.sellPrice} / ${snap.buyPrice}")
                }
            }
            _toastMessage.value = "Synced: $label"
        }
    }

    fun readyLiveOrder(
        side: String,
        lots: Double,
        stopLoss: Double?,
        takeProfit: Double?,
    ) {
        if (lots <= 0.0 || lots > _maxLotCap.value) {
            _toastMessage.value = "Lot size must be between 0.01 and max cap (${_maxLotCap.value})."
            return
        }
        viewModelScope.launch {
            _isExecutingOrder.value = true
            try {
                val res = webController.prepareLiveOrder(side, lots, stopLoss, takeProfit)
                logAction("READY $side $lots -> ${res.message}")
                _toastMessage.value = res.message
            } finally {
                _isExecutingOrder.value = false
            }
        }
    }

    fun requestPlaceLiveOrder(
        side: String,
        lots: Double,
        stopLoss: Double?,
        takeProfit: Double?,
        strategy: String = "",
    ) {
        if (lots <= 0.0 || lots > _maxLotCap.value) {
            _toastMessage.value = "Blocked: $lots lots exceeds max lot cap (${_maxLotCap.value})."
            return
        }
        val live = webController.liveTerminal.value
        val modeLabel = live.accountMode.uppercase()
        val symLabel = live.symbol.ifBlank { "Active Exness pair" }
        val pxLabel = if (side.equals("SELL", ignoreCase = true)) {
            live.sellPrice?.toString() ?: "market"
        } else {
            live.buyPrice?.toString() ?: "market"
        }

        if (_instantExecutionArmed.value) {
            executeLiveOrderNow(side, lots, stopLoss, takeProfit, strategy)
        } else {
            _pendingConfirmation.value = PendingConfirmationAction(
                title = "PLACE LIVE ${side.uppercase()} $lots $symLabel",
                description = "Account: $modeLabel\nSide: ${side.uppercase()} @ $pxLabel\nVolume: $lots lots\nSL: ${stopLoss ?: "None"} | TP: ${takeProfit ?: "None"}",
                actionType = "PLACE_LIVE_ORDER",
                onCustomConfirm = {
                    executeLiveOrderNow(side, lots, stopLoss, takeProfit, strategy)
                },
            )
        }
    }

    private fun executeLiveOrderNow(
        side: String,
        lots: Double,
        stopLoss: Double?,
        takeProfit: Double?,
        strategy: String,
    ) {
        viewModelScope.launch {
            _isExecutingOrder.value = true
            try {
                val res = webController.placeLiveOrder(side, lots, stopLoss, takeProfit)
                logAction("PLACE $side $lots -> ${res.message}")
                _toastMessage.value = res.message
                if (res.ok) {
                    val sym = res.symbol.ifBlank { "XAUUSD" }
                    val fillPrice = res.executedPrice ?: PnlCalculator.specFor(sym).defaultPrice
                    repository.placeOrder(
                        TrackedOrderEntity(
                            symbol = sym,
                            side = side.uppercase(),
                            lots = lots,
                            entryPrice = fillPrice,
                            currentPrice = fillPrice,
                            stopLoss = stopLoss,
                            takeProfit = takeProfit,
                            status = "OPEN",
                            strategy = strategy.ifBlank { "Live Exness Execution" },
                            notes = "Executed via Tron Live Deck",
                        ),
                    )
                }
            } finally {
                _isExecutingOrder.value = false
            }
        }
    }

    fun requestCloseLiveOrder(
        symbolFilter: String? = null,
        closeAll: Boolean = false,
        matchingLocalOrder: TrackedOrderEntity? = null,
    ) {
        val label = if (closeAll) {
            "CLOSE ALL LIVE POSITIONS"
        } else {
            "CLOSE ${symbolFilter?.ifBlank { "POSITION" } ?: "POSITION"}"
        }
        if (_instantExecutionArmed.value) {
            executeCloseLiveNow(symbolFilter, closeAll, matchingLocalOrder)
        } else {
            _pendingConfirmation.value = PendingConfirmationAction(
                title = label,
                description = "Tron AI will open Exness Open Orders / Portfolio and click Close${if (closeAll) " All" else ""} for ${symbolFilter ?: "active position"}.",
                actionType = "CLOSE_LIVE_ORDER",
                onCustomConfirm = {
                    executeCloseLiveNow(symbolFilter, closeAll, matchingLocalOrder)
                },
            )
        }
    }

    private fun executeCloseLiveNow(
        symbolFilter: String?,
        closeAll: Boolean,
        matchingLocalOrder: TrackedOrderEntity?,
    ) {
        viewModelScope.launch {
            _isExecutingOrder.value = true
            try {
                val res = webController.closeLivePositions(symbolFilter = symbolFilter, closeAll = closeAll)
                logAction("CLOSE (${if (closeAll) "ALL" else symbolFilter ?: "SINGLE"}) -> ${res.message}")
                _toastMessage.value = res.message
                if (res.ok && matchingLocalOrder != null) {
                    val live = webController.liveTerminal.value
                    val exitPx = if (matchingLocalOrder.side == "BUY") {
                        live.sellPrice ?: matchingLocalOrder.currentPrice
                    } else {
                        live.buyPrice ?: matchingLocalOrder.currentPrice
                    }
                    stopAndCloseOrder(matchingLocalOrder, exitPx, "CLOSED")
                }
            } finally {
                _isExecutingOrder.value = false
            }
        }
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    private fun logAction(entry: String) {
        _actionLog.value = (listOf(entry) + _actionLog.value).take(50)
        val cat = when {
            entry.contains("PLACE", true) || entry.contains("READY", true) ||
                entry.contains("CLOSE", true) || entry.contains("Tracked", true) -> "TRADE"
            entry.contains("Voice", true) || entry.contains("mic", true) -> "VOICE"
            entry.contains("Auto-fetched", true) || entry.contains("YouTube", true) -> "MEDIA"
            entry.contains("AI", true) || entry.contains("BOSS", true) ||
                entry.contains("Spontaneous", true) -> "AI"
            else -> "SYSTEM"
        }
        viewModelScope.launch {
            runCatching { repository.logAction(cat, entry) }
        }
    }

    fun scanElementsOnly() {
        viewModelScope.launch {
            val snapshot = webController.capturePageSnapshot()
            logAction("Scanned ${snapshot.elements.size} controls on ${snapshot.title}")
            _toastMessage.value = "Found ${snapshot.elements.size} clickable controls."
        }
    }

    fun analyzeCurrentPage(userGoal: String = "") {
        viewModelScope.launch {
            _analysisState.value = AnalysisUiState.Scanning
            try {
                val snapshot = webController.capturePageSnapshot()
                logAction("AI vision scan started on ${snapshot.url}")
                val result = aiEngine.analyzeExnessPage(snapshot, userGoal)
                _lastAnalysis.value = result
                _analysisState.value = AnalysisUiState.Success(result)
                logAction("AI signal: ${result.symbolDetected} ${result.marketBias} (${result.confidenceScore}%)")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Analysis timed out", e)
                _analysisState.value = AnalysisUiState.Error(
                    "Analysis timed out. Check connection and try again.",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Page analysis failed", e)
                _analysisState.value = AnalysisUiState.Error(
                    e.localizedMessage ?: "AI analysis failed. Verify Firebase AI Logic setup.",
                )
            }
        }
    }

    fun handleSuggestedAction(action: SuggestedBrowserAction) {
        when (action.type) {
            "SCROLL_DOWN" -> {
                webController.scrollBy(520, "Scrolled down")
                logAction("Scrolled down (${action.label})")
            }
            "SCROLL_UP" -> {
                webController.scrollBy(-520, "Scrolled up")
                logAction("Scrolled up (${action.label})")
            }
            "ZOOM_IN" -> {
                webController.zoomIn()
                logAction("Zoomed in")
            }
            "ZOOM_OUT" -> {
                webController.zoomOut()
                logAction("Zoomed out")
            }
            "NAVIGATE" -> {
                action.targetUrl?.let { url ->
                    if (webController.navigateTo(url)) {
                        logAction("Navigated to $url")
                        _toastMessage.value = "Navigating to Exness page..."
                    }
                }
            }
            "PREPARE_ORDER", "CLICK_INDEX" -> {
                val bypassConfirm = _sessionState.value.bossOutEnabled || _instantExecutionArmed.value
                if (action.isSensitive && !bypassConfirm) {
                    _pendingConfirmation.value = PendingConfirmationAction(
                        title = action.label,
                        description = action.reason.ifBlank { "Click live Exness control #${action.elementIndex}." },
                        elementIndex = action.elementIndex,
                        targetUrl = action.targetUrl,
                        actionType = action.type,
                    )
                } else if (action.elementIndex != null) {
                    executeClickNow(action.elementIndex, action.label)
                } else {
                    _toastMessage.value = "Action prepared: ${action.label}"
                }
            }
        }
    }

    fun requestDomElementClick(element: DomElement) {
        val bypassConfirm = _sessionState.value.bossOutEnabled || _instantExecutionArmed.value
        if (element.isSensitive && !bypassConfirm) {
            _pendingConfirmation.value = PendingConfirmationAction(
                title = "Click \"${element.label}\"",
                description = "This control matches a trading/sensitive keyword (<${element.tag}>, idx #${element.index}). Confirm before Tron AI clicks it in Exness.",
                elementIndex = element.index,
                targetUrl = null,
                actionType = "CLICK_INDEX",
            )
        } else {
            executeClickNow(element.index, element.label)
        }
    }

    fun confirmPendingAction() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        val custom = pending.onCustomConfirm
        if (custom != null) {
            custom.invoke()
            return
        }
        val idx = pending.elementIndex
        if (idx != null) {
            executeClickNow(idx, pending.title)
        } else {
            _toastMessage.value = "Confirmed: ${pending.title}. Review order on the Exness Terminal tab."
            logAction("Confirmed action: ${pending.title}")
        }
    }

    fun dismissPendingAction() {
        _pendingConfirmation.value = null
    }

    private fun executeClickNow(index: Int, label: String) {
        viewModelScope.launch {
            val result = webController.clickElement(index)
            logAction("Click #$index ($label) -> $result")
            _toastMessage.value = result
        }
    }

    fun researchStrategy(symbol: String, timeframe: String, style: String, customPrompt: String) {
        viewModelScope.launch {
            _strategyState.value = StrategyUiState.Loading
            try {
                val draft = aiEngine.researchStrategy(symbol, timeframe, style, customPrompt)
                _strategyState.value = StrategyUiState.Ready(draft)
                logAction("Generated strategy: ${draft.title} ($symbol $timeframe)")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Strategy search timed out", e)
                _strategyState.value = StrategyUiState.Error("Strategy request timed out. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Strategy research failed", e)
                _strategyState.value = StrategyUiState.Error(
                    e.localizedMessage ?: "Could not generate strategy.",
                )
            }
        }
    }

    fun saveStrategyDraft(draft: StrategyDraft) {
        viewModelScope.launch {
            repository.saveStrategy(
                StrategyEntity(
                    title = draft.title,
                    symbol = draft.symbol,
                    timeframe = draft.timeframe,
                    style = draft.style,
                    summary = draft.summary,
                    entryRules = draft.entryRules,
                    exitRules = draft.exitRules,
                    riskRules = draft.riskRules,
                    indicators = draft.indicators,
                ),
            )
            _toastMessage.value = "Saved strategy: ${draft.title}"
            logAction("Saved strategy to library: ${draft.title}")
        }
    }

    fun deleteStrategy(id: Long) {
        viewModelScope.launch { repository.deleteStrategy(id) }
    }

    fun sendCopilotPrompt(prompt: String, fromVoice: Boolean = false) {
        val clean = prompt.trim()
        if (clean.isEmpty() || _isChatStreaming.value) return

        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = clean,
            isFromVoice = fromVoice,
        )
        val historySnapshot = _chatMessages.value

        _chatMessages.value = historySnapshot + userMsg
        persistChatMessage(userMsg)
        _isChatStreaming.value = true

        viewModelScope.launch {
            try {
                val contextSummary = buildCurrentPageContext()
                val cmd = aiEngine.sendCopilotCommand(
                    userMessage = clean,
                    pageContextSummary = contextSummary,
                    bossOutActive = _sessionState.value.bossOutEnabled,
                    instantArmed = _instantExecutionArmed.value,
                    history = historySnapshot,
                )
                val badge = dispatchCopilotCommand(cmd)
                _latestLiveThought.value = cmd.replyText
                if (cmd.commandType.equals("SHOW_IMAGE", ignoreCase = true)) {
                    val imgQ = cmd.imageQuery ?: clean
                    fetchImagesIntoChat(imgQ, introText = cmd.replyText)
                } else {
                    appendAssistantMessage(
                        text = cmd.replyText,
                        commandBadge = badge,
                        youtubeQuery = cmd.youtubeQuery,
                        musicQuery = cmd.musicQuery,
                        category = when (cmd.commandType.uppercase()) {
                            "PLAY_YOUTUBE" -> "YOUTUBE"
                            "PLAY_SONG" -> "MUSIC"
                            else -> null
                        },
                    )
                }
                voiceManager.speak(cmd.replyText, flush = true)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                val msg = "Timed out waiting for Gemini, Boss. Please repeat your command."
                appendAssistantMessage(text = msg)
                voiceManager.speak(msg, flush = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Copilot error", e)
                appendAssistantMessage(text = "AI Error: ${e.localizedMessage ?: "Request failed."}")
            } finally {
                _isChatStreaming.value = false
            }
        }
    }

    private fun dispatchCopilotCommand(cmd: CopilotCommandResponse): String? {
        return when (cmd.commandType.uppercase()) {
            "READY_ORDER" -> {
                val side = cmd.side?.uppercase() ?: "BUY"
                val lots = (cmd.lots ?: 0.01).coerceIn(0.01, _maxLotCap.value)
                readyLiveOrder(side, lots, cmd.stopLoss, cmd.takeProfit)
                "READY $side $lots"
            }
            "PLACE_ORDER" -> {
                val side = cmd.side?.uppercase() ?: "BUY"
                val lots = (cmd.lots ?: 0.01).coerceIn(0.01, _maxLotCap.value)
                requestPlaceLiveOrder(side, lots, cmd.stopLoss, cmd.takeProfit, strategy = "Tron Voice/Chat")
                if (_sessionState.value.bossOutEnabled || _instantExecutionArmed.value) {
                    "EXECUTED $side $lots"
                } else {
                    "CONFIRM $side $lots"
                }
            }
            "CLOSE_ORDER" -> {
                requestCloseLiveOrder(symbolFilter = cmd.symbol, closeAll = false)
                "CLOSE ${cmd.symbol ?: "POSITION"}"
            }
            "CLOSE_ALL" -> {
                requestCloseLiveOrder(symbolFilter = null, closeAll = true)
                "CLOSE ALL"
            }
            "CLICK_INDEX" -> {
                val idx = cmd.elementIndex ?: return null
                val el = webController.state.value.lastElements.firstOrNull { it.index == idx }
                if (el != null) {
                    requestDomElementClick(el)
                } else {
                    executeClickNow(idx, "Control #$idx")
                }
                "CLICK #$idx"
            }
            "SCROLL_DOWN" -> {
                webController.scrollBy(520, "Scrolled down")
                "SCROLLED DOWN"
            }
            "SCROLL_UP" -> {
                webController.scrollBy(-520, "Scrolled up")
                "SCROLLED UP"
            }
            "ZOOM_IN" -> {
                webController.zoomIn()
                "ZOOMED IN"
            }
            "ZOOM_OUT" -> {
                webController.zoomOut()
                "ZOOMED OUT"
            }
            "ANALYZE_PAGE" -> {
                analyzeCurrentPage()
                "ANALYZING CHART"
            }
            "NAVIGATE" -> {
                cmd.targetUrl?.let { url ->
                    webController.navigateTo(url)
                    "OPENED EXNESS"
                }
            }
            "PLAY_YOUTUBE" -> {
                val q = cmd.youtubeQuery ?: "forex gold price action setup"
                openYouTubeInChat(q, isSong = false)
                "AUTO VIDEO: ${q.take(20)}"
            }
            "PLAY_SONG" -> {
                val q = cmd.musicQuery ?: cmd.youtubeQuery ?: "chill lofi beats focus music"
                openYouTubeInChat(q, isSong = true)
                "AUTO SONG: ${q.take(20)}"
            }
            "SHOW_IMAGE" -> {
                "FETCHING IMAGE"
            }
            else -> null
        }
    }

    fun placeTrackedOrder(
        symbol: String,
        side: String,
        lots: Double,
        entryPrice: Double,
        stopLoss: Double?,
        takeProfit: Double?,
        strategy: String,
        notes: String,
    ) {
        viewModelScope.launch {
            val cleanSym = symbol.trim().uppercase().ifBlank { "XAUUSD" }
            repository.placeOrder(
                TrackedOrderEntity(
                    symbol = cleanSym,
                    side = side.uppercase(),
                    lots = lots,
                    entryPrice = entryPrice,
                    currentPrice = entryPrice,
                    stopLoss = stopLoss,
                    takeProfit = takeProfit,
                    status = "OPEN",
                    strategy = strategy,
                    notes = notes,
                ),
            )
            logAction("Tracked $side $lots $cleanSym @ ${PnlCalculator.formatPrice(cleanSym, entryPrice)}")
            _toastMessage.value = "Tracked $side $lots $cleanSym order."
        }
    }

    fun updateOrderCurrentPrice(order: TrackedOrderEntity, newPrice: Double) {
        viewModelScope.launch {
            val calc = PnlCalculator.calculatePnl(
                symbol = order.symbol,
                side = order.side,
                lots = order.lots,
                entryPrice = order.entryPrice,
                currentOrExitPrice = newPrice,
                stopLoss = order.stopLoss,
                takeProfit = order.takeProfit,
            )
            repository.updateOrder(order.copy(currentPrice = newPrice, realizedPnl = calc.netPnl))
        }
    }

    fun stopAndCloseOrder(order: TrackedOrderEntity, exitPrice: Double, statusLabel: String = "STOPPED") {
        viewModelScope.launch {
            val calc = PnlCalculator.calculatePnl(
                symbol = order.symbol,
                side = order.side,
                lots = order.lots,
                entryPrice = order.entryPrice,
                currentOrExitPrice = exitPrice,
                stopLoss = order.stopLoss,
                takeProfit = order.takeProfit,
            )
            repository.updateOrder(
                order.copy(
                    currentPrice = exitPrice,
                    realizedPnl = calc.netPnl,
                    status = statusLabel,
                    closedAt = System.currentTimeMillis(),
                ),
            )
            val formatted = PnlCalculator.formatMoney(calc.netPnl)
            logAction("Closed ${order.symbol} ${order.side} ($statusLabel): $formatted")
            _toastMessage.value = "Position stopped ($formatted)."
        }
    }

    fun deleteOrder(id: Long) {
        viewModelScope.launch { repository.deleteOrder(id) }
    }

    fun saveFullAttackReport(analysis: TradeAnalysisResult, projectedPnl: Double = 0.0) {
        viewModelScope.launch {
            val report = TradeReportEntity(
                symbol = analysis.symbolDetected,
                bias = analysis.marketBias,
                confidence = analysis.confidenceScore,
                chartPattern = analysis.chartPattern,
                summary = analysis.summary,
                entryZone = analysis.entryZone,
                stopLoss = analysis.stopLoss,
                takeProfit = analysis.takeProfit,
                riskRewardRatio = analysis.riskRewardRatio,
                predictedNextMove = analysis.predictedNextMove,
                strategyUsed = analysis.recommendedStrategy,
                indicatorsText = analysis.indicatorsRead.joinToString("\n"),
                actionLogText = _actionLog.value.take(15).joinToString("\n"),
                riskWarningsText = analysis.riskWarnings.joinToString("\n"),
                projectedPnl = projectedPnl,
                pageUrl = analysis.pageUrl,
            )
            repository.saveReport(report)
            _toastMessage.value = "Full Attack Report saved for ${analysis.symbolDetected}."
            logAction("Saved full attack report (${analysis.symbolDetected})")
        }
    }

    fun deleteReport(id: Long) {
        viewModelScope.launch { repository.deleteReport(id) }
    }

    override fun onCleared() {
        timerJob?.cancel()
        bossAutoCycleJob?.cancel()
        thinkingLoopJob?.cancel()
        voiceManager.release()
        webController.detach()
        super.onCleared()
    }
}
