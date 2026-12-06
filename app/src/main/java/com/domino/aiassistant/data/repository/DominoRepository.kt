package com.domino.aiassistant.data.repository

import com.domino.aiassistant.data.database.AnalysisResultEntity
import com.domino.aiassistant.data.database.DetectedTileEntity
import com.domino.aiassistant.data.database.DominoDao
import com.domino.aiassistant.data.database.GameSessionEntity
import com.domino.aiassistant.data.database.MoveHistoryEntity
import com.domino.aiassistant.data.database.PerformanceStatsTuple
import com.domino.aiassistant.data.preferences.AssistantPreferencesRepository
import com.domino.aiassistant.engine.AssistantSettings
import kotlinx.coroutines.flow.Flow

class DominoRepository(
    private val dao: DominoDao,
    private val preferencesRepository: AssistantPreferencesRepository
) {
    val settings: Flow<AssistantSettings> = preferencesRepository.settingsFlow
    val allSessions: Flow<List<GameSessionEntity>> = dao.observeAllSessions()
    val latestSession: Flow<GameSessionEntity?> = dao.observeLatestSession()
    val latestAnalysis: Flow<AnalysisResultEntity?> = dao.observeLatestAnalysis()
    val performanceStats: Flow<PerformanceStatsTuple> = dao.observePerformanceStats()

    fun observeDetectedTiles(sessionId: Long): Flow<List<DetectedTileEntity>> =
        dao.observeDetectedTilesForSession(sessionId)

    fun observeMoves(sessionId: Long): Flow<List<MoveHistoryEntity>> =
        dao.observeMovesForSession(sessionId)

    fun observeAnalyses(sessionId: Long): Flow<List<AnalysisResultEntity>> =
        dao.observeAnalysesForSession(sessionId)

    suspend fun updateSettings(transform: (AssistantSettings) -> AssistantSettings) {
        preferencesRepository.updateSettings(transform)
    }

    suspend fun resetSettings() {
        preferencesRepository.resetToDefaults()
    }

    suspend fun createSession(session: GameSessionEntity): Long = dao.insertSession(session)

    suspend fun updateSession(session: GameSessionEntity) = dao.updateSession(session)

    suspend fun deleteSession(sessionId: Long) = dao.deleteSessionById(sessionId)

    suspend fun clearHistory() = dao.clearAllSessions()

    suspend fun saveDetectedTiles(tiles: List<DetectedTileEntity>) = dao.insertDetectedTiles(tiles)

    suspend fun recordMove(move: MoveHistoryEntity): Long = dao.insertMove(move)

    suspend fun saveAnalysisResult(result: AnalysisResultEntity): Long = dao.insertAnalysisResult(result)
}
