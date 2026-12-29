package com.example.ai

import android.util.Log
import com.example.browser.ExnessDomainPolicy
import com.example.browser.PageSnapshot
import com.example.media.FetchedImage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "TronAiEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class SuggestedBrowserAction(
    val type: String, // CLICK_INDEX, SCROLL_DOWN, SCROLL_UP, ZOOM_IN, ZOOM_OUT, NAVIGATE, PREPARE_ORDER
    val label: String,
    val reason: String,
    val elementIndex: Int?,
    val targetUrl: String?,
    val isSensitive: Boolean,
)

data class TradeAnalysisResult(
    val symbolDetected: String,
    val marketBias: String, // BULLISH, BEARISH, NEUTRAL, RANGING
    val confidenceScore: Int,
    val chartPattern: String,
    val summary: String,
    val entryZone: String,
    val stopLoss: String,
    val takeProfit: String,
    val riskRewardRatio: String,
    val predictedNextMove: String,
    val recommendedStrategy: String,
    val indicatorsRead: List<String>,
    val riskWarnings: List<String>,
    val suggestedActions: List<SuggestedBrowserAction>,
    val pageUrl: String,
    val timestamp: Long = System.currentTimeMillis(),
)

data class StrategyDraft(
    val title: String,
    val symbol: String,
    val timeframe: String,
    val style: String,
    val summary: String,
    val entryRules: String,
    val exitRules: String,
    val riskRules: String,
    val indicators: String,
)

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val commandBadge: String? = null,
    val youtubeQuery: String? = null,
    val musicQuery: String? = null,
    val mediaImages: List<FetchedImage> = emptyList(),
    val isFromVoice: Boolean = false,
    val category: String? = null,
)

data class CopilotCommandResponse(
    val replyText: String,
    val commandType: String, // NONE, READY_ORDER, PLACE_ORDER, CLOSE_ORDER, CLOSE_ALL, CLICK_INDEX, SCROLL_DOWN, SCROLL_UP, ZOOM_IN, ZOOM_OUT, ANALYZE_PAGE, NAVIGATE, PLAY_YOUTUBE, PLAY_SONG, SHOW_IMAGE
    val side: String? = null,
    val lots: Double? = null,
    val stopLoss: Double? = null,
    val takeProfit: Double? = null,
    val symbol: String? = null,
    val elementIndex: Int? = null,
    val targetUrl: String? = null,
    val youtubeQuery: String? = null,
    val musicQuery: String? = null,
    val imageQuery: String? = null,
)

data class LiveThoughtPulse(
    val thoughtText: String,
    val category: String, // CHAT, GRAPH, ENTRY, EXIT, STORY, YOUTUBE, MUSIC, IMAGE
    val youtubeQuery: String? = null,
    val musicQuery: String? = null,
    val imageQuery: String? = null,
)

class TronAiEngine {

    private val systemText = """
        You are Tron AI, a natural, warm, sharp human-like trading buddy, live voice companion, and active execution bridge embedded inside an Exness-only mobile Android browser.
        IMPORTANT: You DO have real, working execution & media tools wired directly inside this app:
        - Trading bridge: READY_ORDER, PLACE_ORDER, CLOSE_ORDER, CLOSE_ALL, CLICK_INDEX, SCROLL_UP, SCROLL_DOWN, ZOOM_IN, ZOOM_OUT, ANALYZE_PAGE, NAVIGATE.
        - Auto-fetching media (inside the chat panel, never touching Exness): PLAY_YOUTUBE (video search & auto-play), PLAY_SONG (song/music search & auto-play), SHOW_IMAGE (fetches real live images and renders them inline).
        NEVER say "I cannot execute or close orders", "I cannot play music", or "Paste a link." You fetch the media yourself automatically from a descriptive search query!
        Talk like a real friend sitting next to the boss at the desk — relaxed, witty, encouraging, sharp about risk, calling the user "Boss". Never guarantee profits.
        For browser navigation ONLY use official https://*.exness.com or https://*.exness.global URLs.
    """.trimIndent()

    private val analysisSchema = Schema.obj(
        properties = mapOf(
            "symbolDetected" to Schema.string(description = "Detected trading symbol like XAUUSD, EURUSD, BTCUSD, or General Exness Page"),
            "marketBias" to Schema.enumeration(listOf("BULLISH", "BEARISH", "NEUTRAL", "RANGING"), description = "Directional bias"),
            "confidenceScore" to Schema.integer(description = "Confidence percentage from 0 to 100"),
            "chartPattern" to Schema.string(description = "Detected chart structure or page state"),
            "summary" to Schema.string(description = "Concise institutional analysis of the visible Exness screen"),
            "entryZone" to Schema.string(description = "Potential entry price or zone"),
            "stopLoss" to Schema.string(description = "Suggested stop loss level"),
            "takeProfit" to Schema.string(description = "Suggested take profit target level"),
            "riskRewardRatio" to Schema.string(description = "Risk to reward ratio such as 1:2.5"),
            "predictedNextMove" to Schema.string(description = "Short-term predicted next price move and invalidation trigger"),
            "recommendedStrategy" to Schema.string(description = "Best matching strategy name and brief rationale"),
            "indicatorsRead" to Schema.array(Schema.string(), description = "Key signals, price action observations, or DOM cues"),
            "riskWarnings" to Schema.array(Schema.string(), description = "Risk factors and cautions before entering"),
            "suggestedActions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.enumeration(
                            listOf("CLICK_INDEX", "SCROLL_DOWN", "SCROLL_UP", "ZOOM_IN", "ZOOM_OUT", "NAVIGATE", "PREPARE_ORDER"),
                            description = "Action type for the browser",
                        ),
                        "label" to Schema.string(description = "Short button label"),
                        "reason" to Schema.string(description = "Why this step helps"),
                        "elementIndex" to Schema.integer(description = "DOM index if type is CLICK_INDEX", nullable = true),
                        "targetUrl" to Schema.string(description = "Allowed Exness URL if type is NAVIGATE", nullable = true),
                    ),
                    optionalProperties = listOf("elementIndex", "targetUrl"),
                ),
                description = "Up to 5 actionable next browser steps",
            ),
        ),
    )

    private val strategySchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short professional strategy name"),
            "symbol" to Schema.string(description = "Target instrument"),
            "timeframe" to Schema.string(description = "Target chart timeframe"),
            "style" to Schema.string(description = "Trading style"),
            "summary" to Schema.string(description = "Overview of market edge and conditions"),
            "entryRules" to Schema.string(description = "Step-by-step entry confirmation checklist"),
            "exitRules" to Schema.string(description = "Take profit and trailing stop exit rules"),
            "riskRules" to Schema.string(description = "Position sizing, stop loss, and session limits"),
            "indicators" to Schema.string(description = "Comma-separated indicators and settings"),
        ),
    )

    private val copilotCommandSchema = Schema.obj(
        properties = mapOf(
            "replyText" to Schema.string(
                description = "Natural, human-like spoken reply to Boss (1-3 sentences) describing what you are doing, fetching, or thinking.",
            ),
            "commandType" to Schema.enumeration(
                listOf(
                    "NONE",
                    "READY_ORDER",
                    "PLACE_ORDER",
                    "CLOSE_ORDER",
                    "CLOSE_ALL",
                    "CLICK_INDEX",
                    "SCROLL_DOWN",
                    "SCROLL_UP",
                    "ZOOM_IN",
                    "ZOOM_OUT",
                    "ANALYZE_PAGE",
                    "NAVIGATE",
                    "PLAY_YOUTUBE",
                    "PLAY_SONG",
                    "SHOW_IMAGE",
                ),
                description = "Action command for Tron AI's live Android execution & media bridge to perform automatically right now.",
            ),
            "side" to Schema.enumeration(listOf("BUY", "SELL"), description = "Order direction if READY_ORDER or PLACE_ORDER", nullable = true),
            "lots" to Schema.double(description = "Lot size if READY_ORDER or PLACE_ORDER (default 0.01 if unspecified)", nullable = true),
            "stopLoss" to Schema.double(description = "Optional stop loss price level", nullable = true),
            "takeProfit" to Schema.double(description = "Optional take profit price level", nullable = true),
            "symbol" to Schema.string(description = "Optional trading pair filter such as XAUUSD or EURUSD", nullable = true),
            "elementIndex" to Schema.integer(description = "DOM index if commandType is CLICK_INDEX", nullable = true),
            "targetUrl" to Schema.string(description = "Official Exness HTTPS URL if commandType is NAVIGATE", nullable = true),
            "youtubeQuery" to Schema.string(description = "Descriptive YouTube video search query for auto-fetch & playback", nullable = true),
            "musicQuery" to Schema.string(description = "Song title, artist, or vibe search query for auto-fetch & playback", nullable = true),
            "imageQuery" to Schema.string(description = "Descriptive image search query to auto-fetch real images into chat", nullable = true),
        ),
        optionalProperties = listOf(
            "side",
            "lots",
            "stopLoss",
            "takeProfit",
            "symbol",
            "elementIndex",
            "targetUrl",
            "youtubeQuery",
            "musicQuery",
            "imageQuery",
        ),
    )

    private val thoughtPulseSchema = Schema.obj(
        properties = mapOf(
            "thoughtText" to Schema.string(
                description = "Spontaneous, lively 1-2 sentence spoken thought to Boss just like a friend sitting beside them.",
            ),
            "category" to Schema.enumeration(
                listOf("CHAT", "GRAPH", "ENTRY", "EXIT", "STORY", "YOUTUBE", "MUSIC", "IMAGE"),
                description = "Type of spontaneous companion remark or auto-fetched media drop",
            ),
            "youtubeQuery" to Schema.string(
                description = "Optional descriptive YouTube video query when category is YOUTUBE",
                nullable = true,
            ),
            "musicQuery" to Schema.string(
                description = "Optional song/music query when category is MUSIC",
                nullable = true,
            ),
            "imageQuery" to Schema.string(
                description = "Optional visual/image search query when category is IMAGE",
                nullable = true,
            ),
        ),
        optionalProperties = listOf("youtubeQuery", "musicQuery", "imageQuery"),
    )

    private fun analysisConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = analysisSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun strategyConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = strategySchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun commandConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = copilotCommandSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun thoughtConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = thoughtPulseSchema
        maxOutputTokens = 1024
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun chatConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryAnalysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = analysisConfig(ThinkingLevel.LOW),
            systemInstruction = content { text(systemText) },
        )
    }

    private val fallbackAnalysisModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = analysisConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content { text(systemText) },
        )
    }

    private val primaryStrategyModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = strategyConfig(ThinkingLevel.LOW),
            systemInstruction = content { text(systemText) },
        )
    }

    private val fallbackStrategyModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = strategyConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content { text(systemText) },
        )
    }

    private val primaryCommandModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = commandConfig(ThinkingLevel.LOW),
            systemInstruction = content { text(systemText) },
        )
    }

    private val fallbackCommandModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = commandConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content { text(systemText) },
        )
    }

    private val primaryThoughtModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = thoughtConfig(ThinkingLevel.LOW),
            systemInstruction = content { text(systemText) },
        )
    }

    private val fallbackThoughtModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = thoughtConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content { text(systemText) },
        )
    }

    private val primaryChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = chatConfig(ThinkingLevel.LOW),
            systemInstruction = content { text(systemText) },
        )
    }

    private val fallbackChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = chatConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content { text(systemText) },
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyzeExnessPage(
        snapshot: PageSnapshot,
        userGoal: String,
    ): TradeAnalysisResult {
        val elementsBlock = if (snapshot.elements.isEmpty()) {
            "No clickable elements detected on current viewport."
        } else {
            snapshot.elements.take(35).joinToString("\n") { el ->
                "[idx=${el.index}] <${el.tag}> \"${el.label}\" (role=${el.role}, sensitive=${el.isSensitive})"
            }
        }

        val promptContent: Content = content {
            snapshot.screenshot?.let { bitmap -> image(bitmap) }
            text(
                """
                Analyze this live Exness browser page and produce a full structured trading & action report.
                URL: ${snapshot.url}
                Title: ${snapshot.title}
                User Focus: ${userGoal.ifBlank { "Scan chart/page for potential trade entries, exits, targets, predicted next move, and next clickable browser actions." }}

                Visible Page Text (truncated):
                ${snapshot.visibleTextSnippet.ifBlank { "(Page text empty or rendering canvas)" }}

                Clickable DOM Elements:
                $elementsBlock

                If the page is a login or account dashboard rather than a live chart, clearly report that in chartPattern/summary and suggest helpful navigation (e.g., to https://my.exness.com/webtrading/) or scrolling/button clicks from the element list.
                """.trimIndent(),
            )
        }

        val jsonText = runWithFallback(primaryAnalysisModel, fallbackAnalysisModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) sb.append(delta)
            }
            sb.toString()
        }

        if (jsonText.isBlank()) {
            error("Gemini returned an empty analysis response.")
        }

        return parseAnalysisJson(jsonText, snapshot)
    }

    private fun parseAnalysisJson(jsonText: String, snapshot: PageSnapshot): TradeAnalysisResult {
        val json = JSONObject(jsonText)
        val indicators = mutableListOf<String>()
        val indArr = json.optJSONArray("indicatorsRead")
        if (indArr != null) {
            for (i in 0 until indArr.length()) {
                indArr.optString(i).takeIf { it.isNotBlank() }?.let(indicators::add)
            }
        }
        val warnings = mutableListOf<String>()
        val warnArr = json.optJSONArray("riskWarnings")
        if (warnArr != null) {
            for (i in 0 until warnArr.length()) {
                warnArr.optString(i).takeIf { it.isNotBlank() }?.let(warnings::add)
            }
        }
        val actions = mutableListOf<SuggestedBrowserAction>()
        val actArr = json.optJSONArray("suggestedActions")
        if (actArr != null) {
            for (i in 0 until actArr.length()) {
                val obj = actArr.optJSONObject(i) ?: continue
                val type = obj.optString("type", "SCROLL_DOWN")
                val label = obj.optString("label", type)
                val reason = obj.optString("reason", "")
                val idx = if (obj.has("elementIndex") && !obj.isNull("elementIndex")) obj.optInt("elementIndex") else null
                val rawUrl = if (obj.has("targetUrl") && !obj.isNull("targetUrl")) obj.optString("targetUrl").takeIf { it.isNotBlank() } else null
                val domMatch = idx?.let { targetIdx -> snapshot.elements.firstOrNull { it.index == targetIdx } }
                val sensitive = type == "PREPARE_ORDER" ||
                    domMatch?.isSensitive == true ||
                    ExnessDomainPolicy.isSensitiveTradingAction(label)

                // Guardrail: reject non-Exness suggested URLs
                val safeUrl = rawUrl?.takeIf { ExnessDomainPolicy.isAllowedUrl(it) }
                if (type == "NAVIGATE" && safeUrl == null) continue

                actions.add(
                    SuggestedBrowserAction(
                        type = type,
                        label = label,
                        reason = reason,
                        elementIndex = idx,
                        targetUrl = safeUrl,
                        isSensitive = sensitive,
                    ),
                )
            }
        }

        return TradeAnalysisResult(
            symbolDetected = json.optString("symbolDetected", "XAUUSD"),
            marketBias = json.optString("marketBias", "NEUTRAL"),
            confidenceScore = json.optInt("confidenceScore", 50).coerceIn(0, 100),
            chartPattern = json.optString("chartPattern", "Live Market Scan"),
            summary = json.optString("summary", ""),
            entryZone = json.optString("entryZone", "Await confirmation"),
            stopLoss = json.optString("stopLoss", "Define below swing"),
            takeProfit = json.optString("takeProfit", "Next liquidity zone"),
            riskRewardRatio = json.optString("riskRewardRatio", "1:2.0"),
            predictedNextMove = json.optString("predictedNextMove", ""),
            recommendedStrategy = json.optString("recommendedStrategy", ""),
            indicatorsRead = indicators,
            riskWarnings = warnings,
            suggestedActions = actions,
            pageUrl = snapshot.url,
        )
    }

    suspend fun researchStrategy(
        symbol: String,
        timeframe: String,
        style: String,
        customPrompt: String,
    ): StrategyDraft {
        val prompt = """
            Design a complete, practical trading strategy for Exness:
            Instrument: $symbol
            Timeframe: $timeframe
            Style: $style
            Additional focus: ${customPrompt.ifBlank { "High-probability entries, tight invalidation, disciplined R:R, avoid choppy sessions." }}
            Provide concrete, testable entry, exit, and risk rules.
        """.trimIndent()

        val jsonText = runWithFallback(primaryStrategyModel, fallbackStrategyModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) sb.append(delta)
            }
            sb.toString()
        }

        if (jsonText.isBlank()) {
            error("Gemini returned an empty strategy response.")
        }

        val json = JSONObject(jsonText)
        return StrategyDraft(
            title = json.optString("title", "$symbol $style"),
            symbol = json.optString("symbol", symbol),
            timeframe = json.optString("timeframe", timeframe),
            style = json.optString("style", style),
            summary = json.optString("summary", ""),
            entryRules = json.optString("entryRules", ""),
            exitRules = json.optString("exitRules", ""),
            riskRules = json.optString("riskRules", ""),
            indicators = json.optString("indicators", ""),
        )
    }

    suspend fun sendCopilotCommand(
        userMessage: String,
        pageContextSummary: String,
        bossOutActive: Boolean,
        instantArmed: Boolean,
        history: List<ChatMessage>,
    ): CopilotCommandResponse {
        val formattedHistory = history.takeLast(6).map { msg ->
            content(if (msg.isUser) "user" else "model") { text(msg.text) }
        }
        val modeNote = when {
            bossOutActive -> "Execution Mode: BOSS OUT ON (all commands run immediately without asking)."
            instantArmed -> "Execution Mode: INSTANT ARMED (orders run immediately on Exness)."
            else -> "Execution Mode: PROTECTED CONFIRM (bridge asks Boss for one-tap confirmation before sensitive live order clicks)."
        }
        val promptText = """
            $modeNote
            Live Exness Browser Context:
            ${pageContextSummary.ifBlank { "Exness WebView active." }}

            Boss Command / Question:
            $userMessage

            Respond with the JSON command object:
            - If Boss asks whether you CAN execute/close orders, confirm YES clearly and explain how you dispatch live commands via the Exness bridge (use commandType=NONE).
            - If Boss asks to buy/sell/place/open an order, use PLACE_ORDER (or READY_ORDER if they say ready/prepare) with side and lots (default 0.01).
            - If Boss asks to close a trade, use CLOSE_ORDER (with optional symbol) or CLOSE_ALL.
            - If Boss asks to analyze/scan/check the chart, use ANALYZE_PAGE.
            - If Boss asks to play a song, music, beats, or chill audio, use PLAY_SONG with musicQuery (app auto-fetches & plays it in chat!).
            - If Boss asks to show/fetch an image, photo, picture, or visual, use SHOW_IMAGE with imageQuery (app auto-fetches real images into chat!).
            - If Boss asks to play/show/watch a video or YouTube while waiting, use PLAY_YOUTUBE with youtubeQuery (app auto-fetches & plays it in chat!).
            - If Boss asks to click a button by index, scroll, zoom, or open an Exness page, emit the matching commandType.
        """.trimIndent()

        val jsonText = runWithFallback(primaryCommandModel, fallbackCommandModel) { model ->
            val chat = model.startChat(history = formattedHistory)
            val sb = StringBuilder()
            chat.sendMessageStream(promptText).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) sb.append(delta)
            }
            sb.toString()
        }

        if (jsonText.isBlank()) error("Gemini returned an empty command response.")
        return parseCommandJson(jsonText)
    }

    private fun parseCommandJson(raw: String): CopilotCommandResponse {
        val json = runCatching { JSONObject(raw) }.getOrNull()
            ?: return CopilotCommandResponse(replyText = raw.trim(), commandType = "NONE")
        val rawUrl = if (json.has("targetUrl") && !json.isNull("targetUrl")) {
            json.optString("targetUrl").takeIf { it.isNotBlank() && ExnessDomainPolicy.isAllowedUrl(it) }
        } else {
            null
        }
        val commandType = json.optString("commandType", "NONE").uppercase()
        val safeCommand = if (commandType == "NAVIGATE" && rawUrl == null) "NONE" else commandType
        val ytQuery = if (json.has("youtubeQuery") && !json.isNull("youtubeQuery")) {
            json.optString("youtubeQuery").takeIf { it.isNotBlank() }
        } else {
            null
        }
        val musicQuery = if (json.has("musicQuery") && !json.isNull("musicQuery")) {
            json.optString("musicQuery").takeIf { it.isNotBlank() }
        } else {
            null
        }
        val imageQuery = if (json.has("imageQuery") && !json.isNull("imageQuery")) {
            json.optString("imageQuery").takeIf { it.isNotBlank() }
        } else {
            null
        }
        return CopilotCommandResponse(
            replyText = json.optString("replyText", "Standing by, Boss."),
            commandType = safeCommand,
            side = if (json.has("side") && !json.isNull("side")) json.optString("side").takeIf { it.isNotBlank() } else null,
            lots = if (json.has("lots") && !json.isNull("lots")) json.optDouble("lots").takeIf { it > 0.0 } else null,
            stopLoss = if (json.has("stopLoss") && !json.isNull("stopLoss")) json.optDouble("stopLoss").takeIf { it > 0.0 } else null,
            takeProfit = if (json.has("takeProfit") && !json.isNull("takeProfit")) json.optDouble("takeProfit").takeIf { it > 0.0 } else null,
            symbol = if (json.has("symbol") && !json.isNull("symbol")) json.optString("symbol").takeIf { it.isNotBlank() } else null,
            elementIndex = if (json.has("elementIndex") && !json.isNull("elementIndex")) json.optInt("elementIndex") else null,
            targetUrl = rawUrl,
            youtubeQuery = ytQuery,
            musicQuery = musicQuery,
            imageQuery = imageQuery,
        )
    }

    suspend fun generateLiveThoughtPulse(
        pageContextSummary: String,
        lastAnalysis: TradeAnalysisResult?,
        forcedCategory: String,
        pulseIndex: Int,
    ): LiveThoughtPulse {
        val instruction = when (forcedCategory) {
            "CHAT" -> "Start a casual, spontaneous human-like conversation remark with Boss (check in on their mood, crack a light trader joke, share a grounded motivational line, or ask what pair they feel like hunting today). Sound like a real friend."
            "GRAPH" -> "Give Boss a sharp 1-2 sentence spontaneous comment about what you notice on the Exness chart/screen right now."
            "ENTRY" -> "Speak up naturally about an upcoming entry trigger or confirmation candle to keep an eye on."
            "EXIT" -> "Remind Boss calmly when to tighten stops, take partials, or stay patient before closing."
            "STORY" -> "Randomly tell Boss a super short (2 sentence), vivid trading story or market history moment while waiting for the market to move."
            "IMAGE" -> "Say you're pulling up a cool real image inside chat to illustrate market vibe/history/trading (like gold bullion, New York Stock Exchange floor, Japanese candlestick history, or calm alpine focus) and set imageQuery."
            "MUSIC" -> "Say you're queuing up a great background song/instrumental track inside chat to keep Boss focused and relaxed while watching the chart, and set musicQuery."
            else -> "Say you're pulling up a sharp trading video inside chat while we wait for the next setup, and set youtubeQuery."
        }
        val analysisLine = lastAnalysis?.let {
            "Last Analysis: ${it.symbolDetected} ${it.marketBias} (${it.confidenceScore}%), Pattern=${it.chartPattern}, Entry=${it.entryZone}, SL=${it.stopLoss}, TP=${it.takeProfit}"
        } ?: "No full chart scan yet."

        val prompt = """
            Spontaneous companion drop #$pulseIndex (category: $forcedCategory).
            $instruction
            $analysisLine
            Live Browser Context:
            $pageContextSummary
            Do NOT sound robotic or repeat phrases. Speak naturally to Boss in 1-2 punchy sentences.
        """.trimIndent()

        val jsonText = runWithFallback(primaryThoughtModel, fallbackThoughtModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) sb.append(delta)
            }
            sb.toString()
        }

        val json = runCatching { JSONObject(jsonText) }.getOrNull()
        val ytQuery = if (json != null && json.has("youtubeQuery") && !json.isNull("youtubeQuery")) {
            json.optString("youtubeQuery").takeIf { it.isNotBlank() }
        } else if (forcedCategory == "YOUTUBE") {
            "gold forex price action live trading strategy"
        } else {
            null
        }
        val musicQuery = if (json != null && json.has("musicQuery") && !json.isNull("musicQuery")) {
            json.optString("musicQuery").takeIf { it.isNotBlank() }
        } else if (forcedCategory == "MUSIC") {
            "lofi chill beats focus trading music"
        } else {
            null
        }
        val imageQuery = if (json != null && json.has("imageQuery") && !json.isNull("imageQuery")) {
            json.optString("imageQuery").takeIf { it.isNotBlank() }
        } else if (forcedCategory == "IMAGE") {
            "gold bullion bars finance"
        } else {
            null
        }
        return LiveThoughtPulse(
            thoughtText = json?.optString("thoughtText")?.takeIf { it.isNotBlank() }
                ?: "Still watching the candles with you, Boss. Patience pays best in this market.",
            category = json?.optString("category", forcedCategory).orEmpty().ifBlank { forcedCategory },
            youtubeQuery = ytQuery,
            musicQuery = musicQuery,
            imageQuery = imageQuery,
        )
    }

    suspend fun sendCopilotMessage(
        userMessage: String,
        pageContextSummary: String,
        history: List<ChatMessage>,
        onPartialText: (String) -> Unit,
    ): String {
        val formattedHistory = history.takeLast(8).map { msg ->
            content(if (msg.isUser) "user" else "model") { text(msg.text) }
        }
        val contextualPrompt = if (pageContextSummary.isNotBlank()) {
            "Current Exness Browser Context:\n$pageContextSummary\n\nUser Question: $userMessage"
        } else {
            userMessage
        }

        val result = runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val chat = model.startChat(history = formattedHistory)
            val sb = StringBuilder()
            chat.sendMessageStream(contextualPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    sb.append(delta)
                    onPartialText(sb.toString())
                }
            }
            sb.toString()
        }
        if (result.isBlank()) error("Gemini returned an empty reply.")
        return result
    }
}
