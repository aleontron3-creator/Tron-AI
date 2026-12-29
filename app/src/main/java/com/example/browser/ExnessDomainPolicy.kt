package com.example.browser

import android.net.Uri
import java.util.Locale

data class ExnessBookmark(
    val title: String,
    val url: String,
    val description: String,
)

object ExnessDomainPolicy {
    const val DEFAULT_URL = "https://my.exness.com"

    val quickBookmarks: List<ExnessBookmark> = listOf(
        ExnessBookmark("Personal Area", "https://my.exness.com", "Account dashboard & login"),
        ExnessBookmark("Web Terminal", "https://my.exness.com/webtrading/", "Live charts & order execution"),
        ExnessBookmark("Exness Home", "https://www.exness.com", "Markets & trading specs"),
        ExnessBookmark("Analytics", "https://www.exness.com/tools/analytical-tools/", "Market signals & ideas"),
    )

    private val allowedBaseDomains = listOf(
        "exness.com",
        "exness.global",
        "exness.org",
        "exness.trade",
        "exness.eu",
        "exness.uk",
        "exness-affiliates.com",
        "exness-trading.com",
    )

    private val allowedChartEmbedDomains = listOf(
        "tradingview.com",
    )

    private val sensitiveActionKeywords = listOf(
        "buy", "sell", "order", "confirm", "execute", "close", "stop",
        "trade", "deposit", "withdraw", "transfer", "submit", "open position",
        "place", "liquidate", "pay", "delete",
    )

    fun isAllowedUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val trimmed = rawUrl.trim()
        if (trimmed == "about:blank") return true

        // Exness Web Terminal renders its live TradingView chart using blob:https://my.exness.com/... URLs.
        if (trimmed.startsWith("blob:", ignoreCase = true)) {
            val innerUrl = trimmed.substring(5)
            return isAllowedUrl(innerUrl)
        }

        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        if (scheme != "https") return false

        val host = uri.host?.lowercase(Locale.US)?.trimEnd('.') ?: return false
        if (host.isBlank()) return false

        return allowedBaseDomains.any { base ->
            host == base || host.endsWith(".$base")
        }
    }

    fun isAllowedSubframeUrl(rawUrl: String?): Boolean {
        if (isAllowedUrl(rawUrl)) return true
        if (rawUrl.isNullOrBlank()) return false
        val trimmed = rawUrl.trim()
        if (trimmed.startsWith("blob:", ignoreCase = true)) {
            return isAllowedSubframeUrl(trimmed.substring(5))
        }
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        if (scheme != "https") return false
        val host = uri.host?.lowercase(Locale.US)?.trimEnd('.') ?: return false
        return allowedChartEmbedDomains.any { base ->
            host == base || host.endsWith(".$base")
        }
    }

    fun normalizeUserInput(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return DEFAULT_URL
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true)) {
            "https://" + trimmed.removePrefix("http://").removePrefix("HTTP://")
        } else if (!trimmed.startsWith("https://", ignoreCase = true)) {
            "https://$trimmed"
        } else {
            trimmed
        }
        return withScheme
    }

    fun extractHost(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return "unknown"
        return runCatching { Uri.parse(rawUrl).host ?: rawUrl }.getOrDefault(rawUrl)
    }

    fun isSensitiveTradingAction(label: String): Boolean {
        val lower = label.lowercase(Locale.US)
        return sensitiveActionKeywords.any { keyword ->
            Regex("\\b${Regex.escape(keyword)}\\b").containsMatchIn(lower)
        }
    }
}
