package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TradeReportDao {
    @Query("SELECT * FROM trade_reports ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TradeReportEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(report: TradeReportEntity): Long

    @Query("DELETE FROM trade_reports WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface TrackedOrderDao {
    @Query("SELECT * FROM tracked_orders ORDER BY CASE WHEN status = 'OPEN' THEN 0 ELSE 1 END, openedAt DESC")
    fun observeAll(): Flow<List<TrackedOrderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(order: TrackedOrderEntity): Long

    @Update
    suspend fun update(order: TrackedOrderEntity)

    @Query("DELETE FROM tracked_orders WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface StrategyDao {
    @Query("SELECT * FROM strategies ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<StrategyEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(strategy: StrategyEntity): Long

    @Query("DELETE FROM strategies WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ChatHistoryDao {
    @Query("SELECT * FROM chat_history ORDER BY timestamp ASC")
    fun observeAllAsc(): Flow<List<ChatHistoryEntity>>

    @Query("SELECT * FROM chat_history ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 200): List<ChatHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ChatHistoryEntity)

    @Query("DELETE FROM chat_history")
    suspend fun clearAll()
}

@Dao
interface ActionLogDao {
    @Query("SELECT * FROM action_logs ORDER BY createdAt DESC LIMIT 500")
    fun observeRecent(): Flow<List<ActionLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ActionLogEntity): Long

    @Query("DELETE FROM action_logs")
    suspend fun clearAll()
}
