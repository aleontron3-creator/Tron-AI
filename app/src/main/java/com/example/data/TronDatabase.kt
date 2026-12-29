package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TradeReportEntity::class,
        TrackedOrderEntity::class,
        StrategyEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class TronDatabase : RoomDatabase() {
    abstract fun tradeReportDao(): TradeReportDao
    abstract fun trackedOrderDao(): TrackedOrderDao
    abstract fun strategyDao(): StrategyDao

    companion object {
        @Volatile
        private var INSTANCE: TronDatabase? = null

        fun getInstance(context: Context): TronDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TronDatabase::class.java,
                    "tron_ai_local.db",
                ).build().also { INSTANCE = it }
            }
    }
}
