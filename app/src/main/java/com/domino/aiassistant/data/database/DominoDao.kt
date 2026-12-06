package com.domino.aiassistant.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DominoDao {

    @Query("SELECT * FROM game_sessions ORDER BY startedAt DESC")
    fun observeAllSessions(): Flow<List<GameSessionEntity>>

    @Query("SELECT * FROM game_sessions ORDER BY startedAt DESC LIMIT 1")
    fun observeLatestSession(): Flow<GameSessionEntity?>

    @Query("SELECT * FROM detected_tiles WHERE sessionId = :sessionId ORDER BY detectedAt DESC")
    fun observeDetectedTilesForSession(sessionId: Long): Flow<List<DetectedTileEntity>>

    @Query("SELECT * FROM move_history WHERE sessionId = :sessionId ORDER BY moveIndex ASC")
    fun observeMovesForSession(sessionId: Long): Flow<List<MoveHistoryEntity>>

    @Query("SELECT * FROM analysis_results ORDER BY timestamp DESC LIMIT 1")
    fun observeLatestAnalysis(): Flow<AnalysisResultEntity?>

    @Query("SELECT * FROM analysis_results WHERE sessionId = :sessionId ORDER BY timestamp DESC")
    fun observeAnalysesForSession(sessionId: Long): Flow<List<AnalysisResultEntity>>

    @Query(
        """
        SELECT 
            (SELECT COUNT(*) FROM game_sessions) AS totalSessions,
            (SELECT COUNT(*) FROM game_sessions WHERE status = 'WON') AS wonSessions,
            (SELECT COUNT(*) FROM game_sessions WHERE status = 'LOST') AS lostSessions,
            (SELECT COUNT(*) FROM move_history) AS totalMoves,
            (SELECT COUNT(*) FROM move_history WHERE wasRecommendationFollowed = 1) AS followedRecommendations,
            COALESCE((SELECT AVG(processingTimeMs) FROM analysis_results), 0.0) AS avgProcessingTimeMs
        """
    )
    fun observePerformanceStats(): Flow<PerformanceStatsTuple>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: GameSessionEntity): Long

    @Update
    suspend fun updateSession(session: GameSessionEntity)

    @Query("DELETE FROM game_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: Long)

    @Query("DELETE FROM game_sessions")
    suspend fun clearAllSessions()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDetectedTiles(tiles: List<DetectedTileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMove(move: MoveHistoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAnalysisResult(result: AnalysisResultEntity): Long
}
