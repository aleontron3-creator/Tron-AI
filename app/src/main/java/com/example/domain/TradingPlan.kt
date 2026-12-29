package com.example.domain

import java.util.Locale

enum class TradingPlanPreset(
    val id: String,
    val label: String,
    val shortLabel: String,
    val durationMinutes: Long,
    val description: String,
) {
    ONE_HOUR("1h", "1 Hour Trade", "1h", 60L, "Quick intraday session"),
    FIVE_HOURS("5h", "5 Hours", "5h", 300L, "Half-day session window"),
    TWELVE_HOURS("12h", "12 Hours", "12h", 720L, "Full London + NY overlap"),
    TWENTY_FOUR_HOURS("24h", "24 Hours", "24h", 1440L, "Full daily market cycle"),
    TWO_DAYS("2d", "2 Days", "2d", 2880L, "Multi-session swing run"),
    CUSTOM("custom", "Custom Time", "Custom", 0L, "Set exact duration or stop clock"),
}

data class SessionState(
    val selectedPreset: TradingPlanPreset = TradingPlanPreset.ONE_HOUR,
    val customHours: Int = 2,
    val customMinutes: Int = 30,
    val isActive: Boolean = false,
    val startedAtMillis: Long = 0L,
    val stopAtMillis: Long = 0L,
    val remainingMillis: Long = 0L,
    val closeAllOnTimerEnd: Boolean = false,
    val autoScanIntervalMinutes: Int = 0, // 0 = manual only, else periodic AI scan cycle
    val bossOutEnabled: Boolean = false,
    val bossOutLotSize: Double = 0.01,
    val autoPlaceThresholdConfidence: Int = 78,
    val accuracyBoostActive: Boolean = false,
    val previousConfidenceThreshold: Int? = null,
    val lastCycleMessage: String? = null,
    val cyclesCompleted: Int = 0,
) {
    val effectiveDurationMillis: Long
        get() = when (selectedPreset) {
            TradingPlanPreset.CUSTOM ->
                ((customHours.coerceAtLeast(0) * 60L) + customMinutes.coerceAtLeast(0)) * 60_000L
            else -> selectedPreset.durationMinutes * 60_000L
        }.coerceAtLeast(60_000L)

    fun formatRemaining(): String {
        val totalSec = (remainingMillis / 1000L).coerceAtLeast(0L)
        val days = totalSec / 86_400L
        val hours = (totalSec % 86_400L) / 3_600L
        val mins = (totalSec % 3_600L) / 60L
        val secs = totalSec % 60L
        return if (days > 0) {
            String.format(Locale.US, "%dd %02d:%02d:%02d", days, hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
        }
    }
}
