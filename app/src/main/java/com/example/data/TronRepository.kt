package com.example.data

import kotlinx.coroutines.flow.Flow

class TronRepository(
    private val reportDao: TradeReportDao,
    private val orderDao: TrackedOrderDao,
    private val strategyDao: StrategyDao,
    private val chatHistoryDao: ChatHistoryDao,
    private val actionLogDao: ActionLogDao,
) {
    val reports: Flow<List<TradeReportEntity>> = reportDao.observeAll()
    val orders: Flow<List<TrackedOrderEntity>> = orderDao.observeAll()
    val strategies: Flow<List<StrategyEntity>> = strategyDao.observeAll()
    val chatHistory: Flow<List<ChatHistoryEntity>> = chatHistoryDao.observeAllAsc()
    val actionLogs: Flow<List<ActionLogEntity>> = actionLogDao.observeRecent()

    suspend fun saveReport(report: TradeReportEntity): Long = reportDao.insert(report)
    suspend fun deleteReport(id: Long) = reportDao.deleteById(id)

    suspend fun placeOrder(order: TrackedOrderEntity): Long = orderDao.insert(order)
    suspend fun updateOrder(order: TrackedOrderEntity) = orderDao.update(order)
    suspend fun deleteOrder(id: Long) = orderDao.deleteById(id)

    suspend fun saveStrategy(strategy: StrategyEntity): Long = strategyDao.insert(strategy)
    suspend fun deleteStrategy(id: Long) = strategyDao.deleteById(id)

    suspend fun saveChatMessage(entry: ChatHistoryEntity) = chatHistoryDao.insert(entry)
    suspend fun getRecentChatHistory(limit: Int = 200): List<ChatHistoryEntity> = chatHistoryDao.getRecent(limit)
    suspend fun clearChatHistory() = chatHistoryDao.clearAll()

    suspend fun logAction(category: String, message: String): Long =
        actionLogDao.insert(ActionLogEntity(category = category, message = message))
    suspend fun clearActionLogs() = actionLogDao.clearAll()
}
