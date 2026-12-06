package com.domino.aiassistant.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        GameSessionEntity::class,
        DetectedTileEntity::class,
        MoveHistoryEntity::class,
        AnalysisResultEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class DominoDatabase : RoomDatabase() {
    abstract fun dominoDao(): DominoDao

    companion object {
        @Volatile
        private var INSTANCE: DominoDatabase? = null

        fun getInstance(context: Context): DominoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DominoDatabase::class.java,
                    "domino_ai_assistant.db"
                ).build().also { INSTANCE = it }
            }
        }

        fun createInMemory(context: Context): DominoDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                DominoDatabase::class.java
            ).allowMainThreadQueries().build()
        }
    }
}
