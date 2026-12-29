package com.example.ai

import android.util.Log
import com.example.browser.ExnessDomainPolicy
import com.example.browser.PageSnapshot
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
)

class TronAiEngine {

    private val systemText = """
        You are Tron AI, an expert institutional trading assistant embedded inside an Exness-only mobile browser.
        You can see the live Exness WebView screenshot, read the visible market text, and inspect indexed clickable DOM controls.
        Provide disciplined, structured technical analysis, entry/exit levels, stop-loss and take-profit targets, predicted next moves, and strategy recommendations.
        Always include concrete risk warnings and never guarantee profit.
        When recommending browser clicks, ONLY reference element indices that actually exist in the supplied DOM element list.
        When recommending navigation, ONLY use official https://*.exness.com or https://*.exness.global URLs.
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
