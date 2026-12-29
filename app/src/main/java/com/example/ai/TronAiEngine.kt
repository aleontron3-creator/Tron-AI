package com.example.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.browser.ExnessDomainPolicy
import com.example.browser.PageSnapshot
import com.example.media.FetchedImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

private const val TAG = "TronAiEngine"
private const val GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
private const val PRIMARY_MODEL = "gemini-2.5-flash"
private const val FALLBACK_MODEL = "gemini-2.5-flash-lite"
private const val PLACEHOLDER_KEY = "GEMINI_API_KEY_PLACEHOLDER"
private const val PRIMARY_TIMEOUT_SEC = 25L
private const val FALLBACK_TIMEOUT_SEC = 35L
private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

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

private class TransientApiException(message: String, cause: Throwable? = null) : IOException(message, cause)

class TronAiEngine {

    private val primaryClient = OkHttpClient.Builder()
        .connectTimeout(15L, TimeUnit.SECONDS)
        .readTimeout(PRIMARY_TIMEOUT_SEC, TimeUnit.SECONDS)
        .writeTimeout(15L, TimeUnit.SECONDS)
        .build()

    private val fallbackClient = primaryClient.newBuilder()
        .readTimeout(FALLBACK_TIMEOUT_SEC, TimeUnit.SECONDS)
        .build()

    private val systemText = """
        You are Tron AI, a natural, warm, sharp human-like trading buddy, live voice companion, and active execution bridge embedded inside an Exness-only mobile Android browser.
        IMPORTANT: You DO have real, working execution & media tools wired directly inside this app:
        - Trading bridge: READY_ORDER, PLACE_ORDER, CLOSE_ORDER, CLOSE_ALL, CLICK_INDEX, SCROLL_UP, SCROLL_DOWN, ZOOM_IN, ZOOM_OUT, ANALYZE_PAGE, NAVIGATE.
        - Auto-fetching media (inside the chat panel, never touching Exness): PLAY_YOUTUBE (video search & auto-play), PLAY_SONG (song/music search & auto-play), SHOW_IMAGE (fetches real live images and renders them inline).
        NEVER say "I cannot execute or close orders", "I cannot play music", or "Paste a link." You fetch the media yourself automatically from a descriptive search query!
        Talk like a real friend sitting next to the boss at the desk — relaxed, witty, encouraging, sharp about risk, calling the user "Boss". Never guarantee profits.
        For browser navigation ONLY use official https://*.exness.com or https://*.exness.global URLs.
    """.trimIndent()

    private fun requireApiKey(): String {
        val key = BuildConfig.GEMINI_API_KEY.trim()
        if (key.isEmpty() || key == PLACEHOLDER_KEY) {
            throw IllegalStateException(
                "GEMINI_API_KEY is missing. Add your Gemini API key in the Secrets panel in AI Studio and rebuild.",
            )
        }
        return key
    }

    private fun stringSchema(description: String, nullable: Boolean = false): JSONObject =
        JSONObject()
            .put("type", "STRING")
            .put("description", description)
            .apply { if (nullable) put("nullable", true) }

    private fun enumSchema(values: List<String>, description: String, nullable: Boolean = false): JSONObject =
        JSONObject()
            .put("type", "STRING")
            .put("enum", JSONArray(values))
            .put("description", description)
            .apply { if (nullable) put("nullable", true) }

    private fun integerSchema(description: String, nullable: Boolean = false): JSONObject =
        JSONObject()
            .put("type", "INTEGER")
            .put("description", description)
            .apply { if (nullable) put("nullable", true) }

    private fun numberSchema(description: String, nullable: Boolean = false): JSONObject =
        JSONObject()
            .put("type", "NUMBER")
            .put("description", description)
            .apply { if (nullable) put("nullable", true) }

    private fun arraySchema(items: JSONObject, description: String): JSONObject =
        JSONObject()
            .put("type", "ARRAY")
            .put("items", items)
            .put("description", description)

    private fun objSchema(
        properties: Map<String, JSONObject>,
        required: List<String> = properties.keys.toList(),
    ): JSONObject = JSONObject()
        .put("type", "OBJECT")
        .put("properties", JSONObject().apply { properties.forEach { (k, v) -> put(k, v) } })
        .put("required", JSONArray(required))

    private val analysisSchema: JSONObject by lazy {
        val actionItem = objSchema(
            properties = mapOf(
                "type" to enumSchema(
                    listOf("CLICK_INDEX", "SCROLL_DOWN", "SCROLL_UP", "ZOOM_IN", "ZOOM_OUT", "NAVIGATE", "PREPARE_ORDER"),
                    "Action type for the browser",
                ),
                "label" to stringSchema("Short button label"),
                "reason" to stringSchema("Why this step helps"),
                "elementIndex" to integerSchema("DOM index if type is CLICK_INDEX", nullable = true),
                "targetUrl" to stringSchema("Allowed Exness URL if type is NAVIGATE", nullable = true),
            ),
            required = listOf("type", "label", "reason"),
        )
        objSchema(
            properties = mapOf(
                "symbolDetected" to stringSchema("Detected trading symbol like XAUUSD, EURUSD, BTCUSD, or General Exness Page"),
                "marketBias" to enumSchema(listOf("BULLISH", "BEARISH", "NEUTRAL", "RANGING"), "Directional bias"),
                "confidenceScore" to integerSchema("Confidence percentage from 0 to 100"),
                "chartPattern" to stringSchema("Detected chart structure or page state"),
                "summary" to stringSchema("Concise institutional analysis of the visible Exness screen"),
                "entryZone" to stringSchema("Potential entry price or zone"),
                "stopLoss" to stringSchema("Suggested stop loss level"),
                "takeProfit" to stringSchema("Suggested take profit target level"),
                "riskRewardRatio" to stringSchema("Risk to reward ratio such as 1:2.5"),
                "predictedNextMove" to stringSchema("Short-term predicted next price move and invalidation trigger"),
                "recommendedStrategy" to stringSchema("Best matching strategy name and brief rationale"),
                "indicatorsRead" to arraySchema(stringSchema("Signal"), "Key signals, price action observations, or DOM cues"),
                "riskWarnings" to arraySchema(stringSchema("Warning"), "Risk factors and cautions before entering"),
                "suggestedActions" to arraySchema(actionItem, "Up to 5 actionable next browser steps"),
            ),
        )
    }

    private val strategySchema: JSONObject by lazy {
        objSchema(
            properties = mapOf(
                "title" to stringSchema("Short professional strategy name"),
                "symbol" to stringSchema("Target instrument"),
                "timeframe" to stringSchema("Target chart timeframe"),
                "style" to stringSchema("Trading style"),
                "summary" to stringSchema("Overview of market edge and conditions"),
                "entryRules" to stringSchema("Step-by-step entry confirmation checklist"),
                "exitRules" to stringSchema("Take profit and trailing stop exit rules"),
                "riskRules" to stringSchema("Position sizing, stop loss, and session limits"),
                "indicators" to stringSchema("Comma-separated indicators and settings"),
            ),
        )
    }

    private val copilotCommandSchema: JSONObject by lazy {
        objSchema(
            properties = mapOf(
                "replyText" to stringSchema("Natural, human-like spoken reply to Boss (1-3 sentences) describing what you are doing, fetching, or thinking."),
                "commandType" to enumSchema(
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
                    "Action command for Tron AI's live Android execution & media bridge to perform automatically right now.",
                ),
                "side" to enumSchema(listOf("BUY", "SELL"), "Order direction if READY_ORDER or PLACE_ORDER", nullable = true),
                "lots" to numberSchema("Lot size if READY_ORDER or PLACE_ORDER (default 0.01 if unspecified)", nullable = true),
                "stopLoss" to numberSchema("Optional stop loss price level", nullable = true),
                "takeProfit" to numberSchema("Optional take profit price level", nullable = true),
                "symbol" to stringSchema("Optional trading pair filter such as XAUUSD or EURUSD", nullable = true),
                "elementIndex" to integerSchema("DOM index if commandType is CLICK_INDEX", nullable = true),
                "targetUrl" to stringSchema("Official Exness HTTPS URL if commandType is NAVIGATE", nullable = true),
                "youtubeQuery" to stringSchema("Descriptive YouTube video search query for auto-fetch & playback", nullable = true),
                "musicQuery" to stringSchema("Song title, artist, or vibe search query for auto-fetch & playback", nullable = true),
                "imageQuery" to stringSchema("Descriptive image search query to auto-fetch real images into chat", nullable = true),
            ),
            required = listOf("replyText", "commandType"),
        )
    }

    private val thoughtPulseSchema: JSONObject by lazy {
        objSchema(
            properties = mapOf(
                "thoughtText" to stringSchema("Spontaneous, lively 1-2 sentence spoken thought to Boss just like a friend sitting beside them."),
                "category" to enumSchema(
                    listOf("CHAT", "GRAPH", "ENTRY", "EXIT", "STORY", "YOUTUBE", "MUSIC", "IMAGE"),
                    "Type of spontaneous companion remark or auto-fetched media drop",
                ),
                "youtubeQuery" to stringSchema("Optional descriptive YouTube video query when category is YOUTUBE", nullable = true),
                "musicQuery" to stringSchema("Optional song/music query when category is MUSIC", nullable = true),
                "imageQuery" to stringSchema("Optional visual/image search query when category is IMAGE", nullable = true),
            ),
            required = listOf("thoughtText", "category"),
        )
    }

    private fun buildGenerationConfig(maxTokens: Int, schema: JSONObject?): JSONObject =
        JSONObject().apply {
            put("maxOutputTokens", maxTokens)
            if (schema != null) {
                put("responseMimeType", "application/json")
                put("responseSchema", schema)
            }
        }

    private fun bitmapToBase64Jpeg(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    private fun userContent(text: String, screenshot: Bitmap? = null): JSONObject {
        val parts = JSONArray()
        if (screenshot != null) {
            parts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", bitmapToBase64Jpeg(screenshot)),
                ),
            )
        }
        parts.put(JSONObject().put("text", text))
        return JSONObject()
            .put("role", "user")
            .put("parts", parts)
    }

    private fun historyContents(history: List<ChatMessage>, limit: Int): JSONArray =
        JSONArray().apply {
            history.takeLast(limit).forEach { msg ->
                put(
                    JSONObject()
                        .put("role", if (msg.isUser) "user" else "model")
                        .put("parts", JSONArray().put(JSONObject().put("text", msg.text))),
                )
            }
        }

    private fun executeSingleCall(
        client: OkHttpClient,
        model: String,
        apiKey: String,
        bodyJson: JSONObject,
    ): String {
        val url = "$GEMINI_API_BASE/$model:generateContent"
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val apiMsg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message")
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "HTTP ${response.code}"

                if (response.code == 429 || response.code == 503 || response.code == 504) {
                    throw TransientApiException("Gemini temporarily unavailable ($apiMsg)")
                }
                throw IllegalStateException("Gemini API error: $apiMsg")
            }

            val root = JSONObject(raw)
            val candidates = root.optJSONArray("candidates")
                ?: throw IllegalStateException("Gemini returned no candidates.")
            val first = candidates.optJSONObject(0)
                ?: throw IllegalStateException("Gemini returned an empty response.")
            val parts = first.optJSONObject("content")?.optJSONArray("parts")
                ?: throw IllegalStateException("Gemini returned no content parts.")

            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val text = part.optString("text", "")
                if (text.isNotEmpty()) sb.append(text)
            }
            return sb.toString()
        }
    }

    private suspend fun generateWithFallback(
        contents: JSONArray,
        maxTokens: Int,
        schema: JSONObject?,
    ): String = withContext(Dispatchers.IO) {
        val apiKey = requireApiKey()
        val payload = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemText))),
            )
            .put("contents", contents)
            .put("generationConfig", buildGenerationConfig(maxTokens, schema))

        try {
            executeSingleCall(primaryClient, PRIMARY_MODEL, apiKey, payload)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            Log.w(TAG, "Primary model timed out; falling back to $FALLBACK_MODEL", e)
            executeSingleCall(fallbackClient, FALLBACK_MODEL, apiKey, payload)
        } catch (e: TransientApiException) {
            Log.w(TAG, "Primary model hit transient error; falling back to $FALLBACK_MODEL", e)
            executeSingleCall(fallbackClient, FALLBACK_MODEL, apiKey, payload)
        }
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

        val promptText = """
            Analyze this live Exness browser page and produce a full structured trading & action report.
            URL: ${snapshot.url}
            Title: ${snapshot.title}
            User Focus: ${userGoal.ifBlank { "Scan chart/page for potential trade entries, exits, targets, predicted next move, and next clickable browser actions." }}

            Visible Page Text (truncated):
            ${snapshot.visibleTextSnippet.ifBlank { "(Page text empty or rendering canvas)" }}

            Clickable DOM Elements:
            $elementsBlock

            If the page is a login or account dashboard rather than a live chart, clearly report that in chartPattern/summary and suggest helpful navigation (e.g., to https://my.exness.com/webtrading/) or scrolling/button clicks from the element list.
        """.trimIndent()

        val contents = JSONArray().put(userContent(promptText, snapshot.screenshot))
        val jsonText = generateWithFallback(contents, maxTokens = 4096, schema = analysisSchema)
        if (jsonText.isBlank()) error("Gemini returned an empty analysis response.")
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

        val contents = JSONArray().put(userContent(prompt))
        val jsonText = generateWithFallback(contents, maxTokens = 4096, schema = strategySchema)
        if (jsonText.isBlank()) error("Gemini returned an empty strategy response.")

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

        val contents = historyContents(history, limit = 6).put(userContent(promptText))
        val jsonText = generateWithFallback(contents, maxTokens = 2048, schema = copilotCommandSchema)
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

        val contents = JSONArray().put(userContent(prompt))
        val jsonText = generateWithFallback(contents, maxTokens = 1024, schema = thoughtPulseSchema)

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
        val contextualPrompt = if (pageContextSummary.isNotBlank()) {
            "Current Exness Browser Context:\n$pageContextSummary\n\nUser Question: $userMessage"
        } else {
            userMessage
        }

        val contents = historyContents(history, limit = 8).put(userContent(contextualPrompt))
        val result = generateWithFallback(contents, maxTokens = 2048, schema = null)
        if (result.isBlank()) error("Gemini returned an empty reply.")
        onPartialText(result)
        return result
    }
}
