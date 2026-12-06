package com.domino.aiassistant.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.domino.aiassistant.data.database.AnalysisResultEntity
import com.domino.aiassistant.data.database.DetectedTileEntity
import com.domino.aiassistant.data.database.DominoDatabase
import com.domino.aiassistant.data.database.GameSessionEntity
import com.domino.aiassistant.data.database.MoveHistoryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DominoDatabaseTest {

    private lateinit var database: DominoDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = DominoDatabase.createInMemory(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun insertSessionMovesTilesAndAnalysis_updatesStatsAndFlows() = runTest {
        val dao = database.dominoDao()

        val sessionId = dao.insertSession(
            GameSessionEntity(
                playerCount = 2,
                initialTileCount = 7,
                drawRule = "DRAW_UNTIL_PLAYABLE",
                playerScore = 30,
                opponentScore = 14,
                status = "WON"
            )
        )

        dao.insertDetectedTiles(
            listOf(
                DetectedTileEntity(
                    sessionId = sessionId,
                    leftPip = 3,
                    rightPip = 5,
                    zone = "HAND",
                    confidence = 0.94f
                ),
                DetectedTileEntity(
                    sessionId = sessionId,
                    leftPip = 6,
                    rightPip = 6,
                    zone = "BOARD",
                    confidence = 0.98f
                )
            )
        )

        dao.insertMove(
            MoveHistoryEntity(
                sessionId = sessionId,
                moveIndex = 1,
                actor = "PLAYER",
                tileId = "3|5",
                playedSide = "RIGHT",
                recommendedTileId = "3|5",
                recommendedSide = "RIGHT",
                evaluationScore = 0.82,
                wasRecommendationFollowed = true
            )
        )

        dao.insertAnalysisResult(
            AnalysisResultEntity(
                sessionId = sessionId,
                leftOpenEnd = 6,
                rightOpenEnd = 3,
                playerTileCount = 6,
                opponentTileCount = 5,
                marketTileCount = 10,
                bestMoveTileId = "3|5",
                bestMoveSide = "RIGHT",
                winProbability = 0.68f,
                simulationCount = 500,
                processingTimeMs = 42L,
                summaryText = "Play 3|5 on right"
            )
        )

        val sessions = dao.observeAllSessions().first()
        assertEquals(1, sessions.size)
        assertEquals("WON", sessions.first().status)

        val tiles = dao.observeDetectedTilesForSession(sessionId).first()
        assertEquals(2, tiles.size)

        val moves = dao.observeMovesForSession(sessionId).first()
        assertEquals(1, moves.size)
        assertEquals("3|5", moves.first().tileId)

        val latestAnalysis = dao.observeLatestAnalysis().first()
        assertNotNull(latestAnalysis)
        assertEquals(42L, latestAnalysis?.processingTimeMs)

        val stats = dao.observePerformanceStats().first()
        assertEquals(1, stats.totalSessions)
        assertEquals(1, stats.wonSessions)
        assertEquals(1, stats.totalMoves)
        assertEquals(1, stats.followedRecommendations)
        assertEquals(42.0, stats.avgProcessingTimeMs, 0.01)
    }

    @Test
    fun deleteSession_cascadesChildRecords() = runTest {
        val dao = database.dominoDao()
        val sessionId = dao.insertSession(GameSessionEntity(status = "ACTIVE"))
        dao.insertDetectedTiles(
            listOf(
                DetectedTileEntity(
                    sessionId = sessionId,
                    leftPip = 1,
                    rightPip = 2,
                    zone = "HAND",
                    confidence = 0.9f
                )
            )
        )
        dao.insertAnalysisResult(
            AnalysisResultEntity(
                sessionId = sessionId,
                leftOpenEnd = 1,
                rightOpenEnd = 2,
                playerTileCount = 7,
                opponentTileCount = 7,
                marketTileCount = 14,
                bestMoveTileId = "1|2",
                bestMoveSide = "LEFT",
                winProbability = 0.55f,
                simulationCount = 300,
                processingTimeMs = 25L,
                summaryText = "Test"
            )
        )

        dao.deleteSessionById(sessionId)

        assertEquals(0, dao.observeAllSessions().first().size)
        assertEquals(0, dao.observeDetectedTilesForSession(sessionId).first().size)
        assertNull(dao.observeLatestAnalysis().first())
    }
}
