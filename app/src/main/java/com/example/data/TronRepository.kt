package com.example.data

import kotlinx.coroutines.flow.Flow

class TronRepository(
    private val reportDao: TradeReportDao,
    private val orderDao: TrackedOrderDao,
    private val strategyDao: StrategyDao,
) {
    val reports: Flow<List<TradeReportEntity>> = reportDao.observeAll()
    val orders: Flow<List<TrackedOrderEntity>> = orderDao.observeAll()
    val strategies: Flow<List<StrategyEntity>> = strategyDao.observeAll()

    suspend fun saveReport(report: TradeReportEntity): Long = reportDao.insert(report)
    suspend fun deleteReport(id: Long) = reportDao.deleteById(id)

    suspend fun placeOrder(order: TrackedOrderEntity): Long = orderDao.insert(order)
    suspend fun updateOrder(order: TrackedOrderEntity) = orderDao.update(order)
    suspend fun deleteOrder(id: Long) = orderDao.deleteById(id)

    suspend fun saveStrategy(strategy: StrategyEntity): Long = strategyDao.insert(strategy)
    suspend fun deleteStrategy(id: Long) = strategyDao.deleteById(id)
}
