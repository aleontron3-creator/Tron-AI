package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "trade_reports")
data class TradeReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val symbol: String,
    val bias: String,
    val confidence: Int,
    val chartPattern: String,
    val summary: String,
    val entryZone: String,
    val stopLoss: String,
    val takeProfit: String,
    val riskRewardRatio: String,
    val predictedNextMove: String,
    val strategyUsed: String,
    val indicatorsText: String,
    val actionLogText: String,
    val riskWarningsText: String,
    val projectedPnl: Double,
    val pageUrl: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "tracked_orders")
data class TrackedOrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val symbol: String,
    val side: String, // "BUY" or "SELL"
    val lots: Double,
    val entryPrice: Double,
    val currentPrice: Double,
    val stopLoss: Double?,
    val takeProfit: Double?,
    val status: String, // "OPEN", "CLOSED", "STOPPED"
    val realizedPnl: Double = 0.0,
    val strategy: String = "",
    val notes: String = "",
    val openedAt: Long = System.currentTimeMillis(),
    val closedAt: Long? = null,
)

@Entity(tableName = "strategies")
data class StrategyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val symbol: String,
    val timeframe: String,
    val style: String,
    val summary: String,
    val entryRules: String,
    val exitRules: String,
    val riskRules: String,
    val indicators: String,
    val createdAt: Long = System.currentTimeMillis(),
)
