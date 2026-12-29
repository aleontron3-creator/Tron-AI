package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TradeReportEntity::class,
        TrackedOrderEntity::class,
        StrategyEntity::class,
        ChatHistoryEntity::class,
        ActionLogEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class TronDatabase : RoomDatabase() {
    abstract fun tradeReportDao(): TradeReportDao
    abstract fun trackedOrderDao(): TrackedOrderDao
    abstract fun strategyDao(): StrategyDao
    abstract fun chatHistoryDao(): ChatHistoryDao
    abstract fun actionLogDao(): ActionLogDao

    companion object {
        @Volatile
        private var INSTANCE: TronDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS chat_history (
                        id TEXT NOT NULL PRIMARY KEY,
                        isUser INTEGER NOT NULL,
                        text TEXT NOT NULL,
                        commandBadge TEXT,
                        youtubeQuery TEXT,
                        musicQuery TEXT,
                        mediaImagesJson TEXT,
                        isFromVoice INTEGER NOT NULL,
                        category TEXT,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS action_logs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        category TEXT NOT NULL,
                        message TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        fun getInstance(context: Context): TronDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TronDatabase::class.java,
                    "tron_ai_local.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
