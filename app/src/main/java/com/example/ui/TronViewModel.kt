package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ChatMessage
import com.example.ai.StrategyDraft
import com.example.ai.SuggestedBrowserAction
import com.example.ai.TradeAnalysisResult
import com.example.ai.TronAiEngine
import com.example.browser.DomElement
import com.example.browser.ExnessWebController
import com.example.data.StrategyEntity
import com.example.data.TrackedOrderEntity
import com.example.data.TradeReportEntity
import com.example.data.TronDatabase
import com.example.data.TronRepository
import com.example.domain.PnlCalculator
import com.example.domain.SessionState
import com.example.domain.TradingPlanPreset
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
    private val db = TronDatabase.getInstance(application)
    private val repository = TronRepository(
        reportDao = db.tradeReportDao(),
        orderDao = db.trackedOrderDao(),
        strategyDao = db.strategyDao(),
    )
    private val aiEngine = TronAiEngine()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    val webController = ExnessWebController(
        onBlockedExternalUrl = { host ->
            _toastMessage.value = "Blocked external host ($host). Exness-only lock active."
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

    private val _analysisState = MutableStateFlow<AnalysisUiState>(AnalysisUiState.Idle)
    val analysisState: StateFlow<AnalysisUiState> = _analysisState.asStateFlow()

    private val _lastAnalysis = MutableStateFlow<TradeAnalysisResult?>(null)
    val lastAnalysis: StateFlow<TradeAnalysisResult?> = _lastAnalysis.asStateFlow()

    private val _strategyState = MutableStateFlow<StrategyUiState>(StrategyUiState.Idle)
    val strategyState: StateFlow<StrategyUiState> = _strategyState.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(
        listOf(
            ChatMessage(
                id = "welcome",
                isUser = false,
                text = "Tron AI is connected to Gemini AI Logic and locked to Exness. Open the Web Terminal, load your chart, and tap Analyze Page to scan entries, exits, targets, and clickable controls.",
            ),
        ),
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isChatStreaming = MutableStateFlow(false)
    val isChatStreaming: StateFlow<Boolean> = _isChatStreaming.asStateFlow()

    private val _actionLog = MutableStateFlow<List<String>>(emptyList())
    val actionLog: StateFlow<List<String>> = _actionLog.asStateFlow()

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

    private var timerJob: Job? = null
    private var bossAutoCycleJob: Job? = null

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
        _actionLog.value = (listOf(entry) + _actionLog.value).take(25)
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

    fun sendCopilotPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty() || _isChatStreaming.value) return

        val userMsg = ChatMessage(id = UUID.randomUUID().toString(), isUser = true, text = clean)
        val assistantMsgId = UUID.randomUUID().toString()
        val historySnapshot = _chatMessages.value

        _chatMessages.value = historySnapshot + userMsg
        _isChatStreaming.value = true

        viewModelScope.launch {
            try {
                val bState = webController.state.value
                val contextSummary = buildString {
                    appendLine("URL: ${bState.currentUrl}")
                    appendLine("Page title: ${bState.pageTitle}")
                    appendLine("Clickable controls scanned: ${bState.lastElements.size}")
                    _lastAnalysis.value?.let { a ->
                        appendLine("Latest signal: ${a.symbolDetected} ${a.marketBias} (${a.confidenceScore}%), Entry=${a.entryZone}, SL=${a.stopLoss}, TP=${a.takeProfit}")
                    }
                }
                var started = false
                val reply = aiEngine.sendCopilotMessage(
                    userMessage = clean,
                    pageContextSummary = contextSummary,
                    history = historySnapshot,
                    onPartialText = { partial ->
                        if (!started) {
                            started = true
                            _chatMessages.value = _chatMessages.value + ChatMessage(
                                id = assistantMsgId,
                                isUser = false,
                                text = partial,
                            )
                        } else {
                            _chatMessages.value = _chatMessages.value.map { msg ->
                                if (msg.id == assistantMsgId) msg.copy(text = partial) else msg
                            }
                        }
                    },
                )
                if (!started) {
                    _chatMessages.value = _chatMessages.value + ChatMessage(
                        id = assistantMsgId,
                        isUser = false,
                        text = reply,
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                _chatMessages.value = _chatMessages.value + ChatMessage(
                    id = assistantMsgId,
                    isUser = false,
                    text = "Error: Response timed out. Please try again.",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Copilot error", e)
                _chatMessages.value = _chatMessages.value + ChatMessage(
                    id = assistantMsgId,
                    isUser = false,
                    text = "AI Error: ${e.localizedMessage ?: "Request failed."}",
                )
            } finally {
                _isChatStreaming.value = false
            }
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
        webController.detach()
        super.onCleared()
    }
}
