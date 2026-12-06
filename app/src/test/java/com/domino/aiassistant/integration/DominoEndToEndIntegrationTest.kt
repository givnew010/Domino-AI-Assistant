package com.domino.aiassistant.integration

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.RectF
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.domino.aiassistant.data.database.DominoDatabase
import com.domino.aiassistant.data.preferences.AssistantPreferencesRepository
import com.domino.aiassistant.data.repository.DominoRepository
import com.domino.aiassistant.data.repository.GameSessionRecorder
import com.domino.aiassistant.engine.AssistantSettings
import com.domino.aiassistant.engine.DominoGameEngine
import com.domino.aiassistant.engine.DominoTile
import com.domino.aiassistant.engine.GameStateTracker
import com.domino.aiassistant.engine.SessionStatus
import com.domino.aiassistant.engine.TileZone
import com.domino.aiassistant.strategy.RecommendationEngine
import com.domino.aiassistant.vision.DetectedDominoTile
import com.domino.aiassistant.vision.ExtractedVisionState
import com.domino.aiassistant.vision.GameStateExtractor
import com.domino.aiassistant.vision.TileOrientation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DominoEndToEndIntegrationTest {

    private lateinit var database: DominoDatabase
    private lateinit var repository: DominoRepository
    private lateinit var recorder: GameSessionRecorder
    private lateinit var tempDsFile: File

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DominoDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempDsFile = File(context.filesDir, "test_integration_prefs_${System.nanoTime()}.preferences_pb")
        val prefsRepo = AssistantPreferencesRepository(
            PreferenceDataStoreFactory.create { tempDsFile }
        )
        repository = DominoRepository(database.dominoDao(), prefsRepo)
        recorder = GameSessionRecorder(repository)
    }

    @After
    fun tearDown() {
        database.close()
        tempDsFile.delete()
    }

    @Test
    fun endToEndPipeline_onRealWePlayScreenshot_runsQuicklyAndPersistsAnalysis() = runTest {
        val candidates = listOf(
            File("public/assets/aistudio/Screenshot_____-__-__-__-__-__-____com.wejoy.weplay.ar_0ba6aeb2.jpg"),
            File("../public/assets/aistudio/Screenshot_____-__-__-__-__-__-____com.wejoy.weplay.ar_0ba6aeb2.jpg")
        )
        val file = candidates.firstOrNull { it.exists() }
        assertNotNull("Reference WePlay screenshot must exist in workspace", file)

        val bitmap = BitmapFactory.decodeFile(file!!.absolutePath)
        assertNotNull(bitmap)

        val settings = AssistantSettings(simulationCount = 300)
        val extractor = GameStateExtractor()
        val gameEngine = DominoGameEngine()
        val tracker = GameStateTracker(gameEngine)
        val strategyEngine = RecommendationEngine(gameEngine)

        try {
            val visionState = extractor.extract(bitmap, settings.recognitionConfidenceThreshold)
            assertTrue(visionState.isGameScreen)

            val gameState = tracker.processVisionState(visionState, settings)
            assertNotNull(gameState)

            val rec = strategyEngine.recommend(gameState!!, settings.simulationCount, seed = 99L)
            assertNotNull(rec.bestMove)

            val sessionId = recorder.recordSnapshot(
                visionState = visionState,
                gameState = gameState,
                recommendation = rec,
                settings = settings,
                notes = "Real WePlay integration test"
            )
            assertNotNull(sessionId)

            val latestAnalysis = repository.latestAnalysis.first()
            assertNotNull(latestAnalysis)
            assertNotNull(latestAnalysis!!.bestMoveTileId)
            assertTrue(latestAnalysis.processingTimeMs < 2000L)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun gameSessionRecorder_tracksFollowedRecommendationsAndCompletesWonRound() = runTest {
        val settings = AssistantSettings(playerCount = 2, initialTilesPerPlayer = 2)
        val gameEngine = DominoGameEngine()
        val tracker = GameStateTracker(gameEngine)
        val strategyEngine = RecommendationEngine(gameEngine)

        // Turn 1: Player holds [1|6, 2|4], Board has [1|3], ends [3|1]
        val v1 = makeVision(
            hand = listOf(DominoTile(1, 6), DominoTile(2, 4)),
            board = listOf(DominoTile(1, 3)),
            leftEnd = 3,
            rightEnd = 1
        )
        val g1 = tracker.processVisionState(v1, settings)!!
        val r1 = strategyEngine.recommend(g1, simulationCount = 200, seed = 11L)
        val sid = recorder.recordSnapshot(v1, g1, r1, settings)!!

        val recommendedTile = r1.bestMove!!.move.tile!!

        // Turn 2: Player follows AI recommendation and plays recommendedTile, Opponent replies with [4|6]
        val remainingHand = g1.playerHand.filterNot { it.id == recommendedTile.id }
        val v2 = makeVision(
            hand = remainingHand,
            board = listOf(DominoTile(1, 3), recommendedTile, DominoTile(4, 6)),
            leftEnd = 3,
            rightEnd = 4
        )
        val g2 = tracker.processVisionState(v2, settings)!!
        val r2 = strategyEngine.recommend(g2, simulationCount = 200, seed = 12L)
        recorder.recordSnapshot(v2, g2, r2, settings)

        val moves = repository.observeMoves(sid).first()
        assertTrue(moves.any { it.actor == "PLAYER" && it.tileId == recommendedTile.id && it.wasRecommendationFollowed })
        assertTrue(moves.any { it.actor == "OPPONENT" && it.tileId == "4|6" })

        // Turn 3: Player empties remaining hand -> WON
        val lastTile = remainingHand.firstOrNull()
        val v3 = makeVision(
            hand = emptyList(),
            board = v2.trustedBoardTiles + listOfNotNull(lastTile),
            leftEnd = 3,
            rightEnd = 2
        )
        val g3 = tracker.processVisionState(v3, settings)!!
        assertEquals(SessionStatus.WON, g3.status)
        recorder.recordSnapshot(v3, g3, null, settings)

        val stats = repository.performanceStats.first()
        assertEquals(1, stats.totalSessions)
        assertEquals(1, stats.wonSessions)
        assertTrue(stats.followedRecommendations >= 1)
    }

    private fun makeVision(
        hand: List<DominoTile>,
        board: List<DominoTile>,
        leftEnd: Int,
        rightEnd: Int
    ): ExtractedVisionState {
        return ExtractedVisionState(
            isGameScreen = true,
            screenConfidence = 0.96f,
            processingTimeMs = 24L,
            handTiles = hand.mapIndexed { idx, tile ->
                DetectedDominoTile(
                    detectionId = "h_$idx",
                    tile = tile,
                    zone = TileZone.HAND,
                    orientation = TileOrientation.VERTICAL,
                    boundsNormalized = RectF(0.1f, 0.8f, 0.2f, 0.9f),
                    leftHalfConfidence = 0.95f,
                    rightHalfConfidence = 0.95f,
                    confidence = 0.95f
                )
            },
            boardTiles = board.mapIndexed { idx, tile ->
                DetectedDominoTile(
                    detectionId = "b_$idx",
                    tile = tile,
                    zone = TileZone.BOARD,
                    orientation = TileOrientation.HORIZONTAL,
                    boundsNormalized = RectF(0.2f, 0.4f, 0.3f, 0.5f),
                    leftHalfConfidence = 0.95f,
                    rightHalfConfidence = 0.95f,
                    confidence = 0.95f
                )
            },
            leftOpenEnd = leftEnd,
            rightOpenEnd = rightEnd,
            trustedHandTiles = hand,
            trustedBoardTiles = board
        )
    }
}
