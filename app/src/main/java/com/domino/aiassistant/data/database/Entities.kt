package com.domino.aiassistant.data.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "game_sessions")
data class GameSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val startedAt: Long = System.currentTimeMillis(),
    val endedAt: Long? = null,
    val playerCount: Int = 2,
    val initialTileCount: Int = 7,
    val drawRule: String = "DRAW_UNTIL_PLAYABLE",
    val targetScore: Int = 30,
    val playerScore: Int = 0,
    val opponentScore: Int = 0,
    val status: String = "ACTIVE",
    val notes: String = ""
)

@Entity(
    tableName = "detected_tiles",
    foreignKeys = [
        ForeignKey(
            entity = GameSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class DetectedTileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val roundNumber: Int = 1,
    val leftPip: Int,
    val rightPip: Int,
    val zone: String,
    val confidence: Float,
    val isManuallyCorrected: Boolean = false,
    val detectedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "move_history",
    foreignKeys = [
        ForeignKey(
            entity = GameSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class MoveHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val roundNumber: Int = 1,
    val moveIndex: Int,
    val actor: String,
    val tileId: String,
    val playedSide: String,
    val recommendedTileId: String? = null,
    val recommendedSide: String? = null,
    val evaluationScore: Double? = null,
    val confidence: Float = 1.0f,
    val reasonSummary: String = "",
    val wasRecommendationFollowed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "analysis_results",
    foreignKeys = [
        ForeignKey(
            entity = GameSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"])]
)
data class AnalysisResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val timestamp: Long = System.currentTimeMillis(),
    val leftOpenEnd: Int?,
    val rightOpenEnd: Int?,
    val playerTileCount: Int,
    val opponentTileCount: Int,
    val marketTileCount: Int,
    val bestMoveTileId: String?,
    val bestMoveSide: String?,
    val winProbability: Float?,
    val simulationCount: Int,
    val processingTimeMs: Long,
    val summaryText: String
)

data class PerformanceStatsTuple(
    val totalSessions: Int = 0,
    val wonSessions: Int = 0,
    val lostSessions: Int = 0,
    val totalMoves: Int = 0,
    val followedRecommendations: Int = 0,
    val avgProcessingTimeMs: Double = 0.0
)
