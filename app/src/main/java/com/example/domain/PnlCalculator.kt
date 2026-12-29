package com.example.domain

import java.util.Locale
import kotlin.math.abs

data class InstrumentSpec(
    val symbol: String,
    val label: String,
    val contractSize: Double,
    val pipSize: Double,
    val defaultPrice: Double,
    val category: String,
)

data class PnlResult(
    val netPnl: Double,
    val pipsMoved: Double,
    val estimatedMargin: Double,
    val potentialRisk: Double?,
    val potentialReward: Double?,
    val riskRewardRatio: Double?,
    val riskPercentOfBalance: Double?,
)

object PnlCalculator {
    val supportedInstruments: List<InstrumentSpec> = listOf(
        InstrumentSpec("XAUUSD", "Gold / USD", 100.0, 0.1, 2645.50, "Metals"),
        InstrumentSpec("EURUSD", "Euro / USD", 100_000.0, 0.0001, 1.08450, "Forex"),
        InstrumentSpec("GBPUSD", "Pound / USD", 100_000.0, 0.0001, 1.26820, "Forex"),
        InstrumentSpec("USDJPY", "USD / Yen", 100_000.0, 0.01, 152.40, "Forex"),
        InstrumentSpec("GBPJPY", "GBP / Yen", 100_000.0, 0.01, 193.25, "Forex"),
        InstrumentSpec("BTCUSD", "Bitcoin / USD", 1.0, 1.0, 96_450.0, "Crypto"),
        InstrumentSpec("ETHUSD", "Ethereum / USD", 1.0, 0.1, 3_480.0, "Crypto"),
        InstrumentSpec("US30", "Dow Jones 30", 1.0, 1.0, 43_250.0, "Indices"),
        InstrumentSpec("NAS100", "Nasdaq 100", 1.0, 1.0, 21_380.0, "Indices"),
    )

    fun specFor(symbol: String): InstrumentSpec {
        val clean = symbol.trim().uppercase(Locale.US).replace("/", "").replace("M", "").ifBlank { "XAUUSD" }
        return supportedInstruments.firstOrNull { it.symbol == clean }
            ?: supportedInstruments.firstOrNull { clean.contains(it.symbol) }
            ?: InstrumentSpec(
                symbol = symbol.uppercase(Locale.US).ifBlank { "EURUSD" },
                label = symbol.uppercase(Locale.US),
                contractSize = if (clean.contains("XAU")) 100.0 else if (clean.contains("BTC") || clean.contains("ETH") || clean.contains("US30") || clean.contains("NAS")) 1.0 else 100_000.0,
                pipSize = if (clean.contains("JPY")) 0.01 else if (clean.contains("XAU")) 0.1 else if (clean.contains("BTC") || clean.contains("US30") || clean.contains("NAS")) 1.0 else 0.0001,
                defaultPrice = 1.0,
                category = "Custom",
            )
    }

    fun calculatePnl(
        symbol: String,
        side: String,
        lots: Double,
        entryPrice: Double,
        currentOrExitPrice: Double,
        stopLoss: Double? = null,
        takeProfit: Double? = null,
        leverage: Int = 500,
        accountBalance: Double = 1000.0,
    ): PnlResult {
        val spec = specFor(symbol)
        val safeLots = lots.coerceAtLeast(0.0)
        val safeEntry = entryPrice.coerceAtLeast(0.0)
        val safeLeverage = leverage.coerceAtLeast(1)
        val direction = if (side.equals("SELL", ignoreCase = true)) -1.0 else 1.0

        val rawPriceDelta = (currentOrExitPrice - safeEntry) * direction
        val quoteConversion = quoteToUsdFactor(spec.symbol, currentOrExitPrice)
        val netPnl = rawPriceDelta * safeLots * spec.contractSize * quoteConversion
        val pipsMoved = if (spec.pipSize > 0.0) rawPriceDelta / spec.pipSize else 0.0

        val notionalUsd = safeEntry * safeLots * spec.contractSize * quoteToUsdFactor(spec.symbol, safeEntry)
        val estimatedMargin = notionalUsd / safeLeverage.toDouble()

        val potentialRisk = stopLoss?.let { sl ->
            abs(safeEntry - sl) * safeLots * spec.contractSize * quoteToUsdFactor(spec.symbol, safeEntry)
        }
        val potentialReward = takeProfit?.let { tp ->
            abs(tp - safeEntry) * safeLots * spec.contractSize * quoteToUsdFactor(spec.symbol, safeEntry)
        }
        val rrRatio = if (potentialRisk != null && potentialRisk > 0.0 && potentialReward != null) {
            potentialReward / potentialRisk
        } else {
            null
        }
        val riskPct = if (potentialRisk != null && accountBalance > 0.0) {
            (potentialRisk / accountBalance) * 100.0
        } else {
            null
        }

        return PnlResult(
            netPnl = netPnl,
            pipsMoved = pipsMoved,
            estimatedMargin = estimatedMargin,
            potentialRisk = potentialRisk,
            potentialReward = potentialReward,
            riskRewardRatio = rrRatio,
            riskPercentOfBalance = riskPct,
        )
    }

    private fun quoteToUsdFactor(symbol: String, price: Double): Double {
        return when {
            symbol.endsWith("JPY") && price > 0.0 -> 1.0 / price
            else -> 1.0
        }
    }

    fun formatMoney(value: Double): String {
        val sign = if (value > 0.0) "+" else if (value < 0.0) "-" else ""
        return String.format(Locale.US, "%s$%,.2f", sign, abs(value))
    }

    fun formatPrice(symbol: String, price: Double): String {
        val upper = symbol.uppercase(Locale.US)
        return when {
            upper.contains("JPY") -> String.format(Locale.US, "%.3f", price)
            upper.contains("XAU") || upper.contains("BTC") || upper.contains("ETH") || upper.contains("US30") || upper.contains("NAS") ->
                String.format(Locale.US, "%.2f", price)
            else -> String.format(Locale.US, "%.5f", price)
        }
    }
}
