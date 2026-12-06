package com.domino.aiassistant.strategy

import com.domino.aiassistant.engine.AppLanguage
import com.domino.aiassistant.engine.DominoGameEngine
import com.domino.aiassistant.engine.DominoTile
import com.domino.aiassistant.engine.DrawRule
import com.domino.aiassistant.engine.GameState
import com.domino.aiassistant.engine.PlaySide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DominoStrategyEngineTest {

    private val gameEngine = DominoGameEngine()
    private val probabilityEngine = ProbabilityEngine()
    private val recommendationEngine = RecommendationEngine(gameEngine, probabilityEngine)

    @Test
    fun probabilityEngine_hypergeometric_accountsForPoolAndOpponentPasses() {
        // Exact combinatorial sanity check: N=10, K=2, n=5 -> P(X>=1) = 1 - C(8,5)/C(10,5) = 1 - 56/252 = 7/9
        val prob = probabilityEngine.hypergeometricAtLeastOne(populationSize = 10, successStates = 2, sampleDraws = 5)
        assertEquals(7.0 / 9.0, prob, 1e-6)

        val playerHand = listOf(DominoTile(0, 1), DominoTile(2, 3))
        val board = listOf(DominoTile(4, 5))
        val unknown = gameEngine.updateUnknownTiles(playerHand, board)
        val state = GameState(
            playerHand = playerHand,
            boardTiles = board,
            leftOpenEnd = 4,
            rightOpenEnd = 5,
            opponentTileCount = 5,
            marketTileCount = unknown.size - 5,
            unknownTiles = unknown,
            opponentPassedOnNumbers = setOf(6)
        )
        val profile = probabilityEngine.analyzeOpponent(state)
        assertEquals(0.0, profile.pipProbabilities[6]!!.opponentHasAtLeastOneProb, 1e-6)
        assertTrue(6 in profile.estimatedMissingPips)
        assertTrue(profile.estimatedOpponentTotalPoints > 0.0)
    }

    @Test
    fun minimaxSolver_solvesEmptyMarketEndgameAndSelectsForcedWin() {
        // Empty market (unknownTiles == opponentHand):
        // Ends [1 | 2]. Player holds [1|6, 2|3]. Opponent holds [3|4].
        // Option A: Player plays 1|6 LEFT -> ends [6 | 2]. Opponent [3|4] has no match and PASSES.
        //   Player plays 2|3 RIGHT -> empties hand -> FORCED WIN (1.0)!
        // Option B: Player plays 2|3 RIGHT -> ends [1 | 3]. Opponent plays 3|4 RIGHT -> empties hand first -> FORCED LOSS (0.0)!
        val playerHand = listOf(DominoTile(1, 6), DominoTile(2, 3))
        val oppHand = listOf(DominoTile(3, 4))
        val board = gameEngine.generateAllTiles().filterNot { t ->
            playerHand.any { it.id == t.id } || oppHand.any { it.id == t.id }
        }

        val state = GameState(
            playerHand = playerHand,
            boardTiles = board,
            leftOpenEnd = 1,
            rightOpenEnd = 2,
            opponentTileCount = oppHand.size,
            marketTileCount = 0,
            unknownTiles = oppHand
        )

        val rec = recommendationEngine.recommend(state, simulationCount = 500)
        assertEquals(StrategyMode.EXACT_MINIMAX, rec.mode)
        assertNotNull(rec.bestMove)
        assertEquals("1|6", rec.bestMove!!.move.tile?.id)
        assertEquals(PlaySide.LEFT, rec.bestMove!!.move.side)
        assertEquals(1.0f, rec.bestMove!!.winProbability, 1e-4f)
        assertTrue(rec.confidence >= 0.90f)
        assertTrue(rec.alternatives.isNotEmpty())
        assertEquals("2|3", rec.alternatives.first().move.tile?.id)
        assertEquals(0.0f, rec.alternatives.first().winProbability, 1e-4f)
    }

    @Test
    fun monteCarloEngine_evaluatesMidGameMovesQuicklyWithValidReasons() {
        val playerHand = listOf(
            DominoTile(6, 6),
            DominoTile(5, 6),
            DominoTile(3, 6),
            DominoTile(2, 4),
            DominoTile(0, 1)
        )
        val board = listOf(DominoTile(1, 3), DominoTile(3, 5))
        val unknown = gameEngine.updateUnknownTiles(playerHand, board)

        val state = GameState(
            playerHand = playerHand,
            boardTiles = board,
            leftOpenEnd = 1,
            rightOpenEnd = 5,
            opponentTileCount = 6,
            marketTileCount = unknown.size - 6,
            unknownTiles = unknown,
            opponentPassedOnNumbers = setOf(0)
        )

        val rec = recommendationEngine.recommend(state, simulationCount = 400, seed = 42L)
        assertEquals(StrategyMode.MONTE_CARLO, rec.mode)
        assertNotNull(rec.bestMove)
        assertTrue(rec.bestMove!!.move.isPlayTile)
        assertTrue(rec.alternatives.isNotEmpty())
        assertTrue(rec.bestMove!!.winProbability in 0f..1f)
        assertTrue(rec.confidence in 0.5f..0.99f)
        assertTrue(rec.computationTimeMs <= 1000L)
        val arExplanation = StrategyExplanationFormatter.formatReasons(rec.bestMove!!.reasons, AppLanguage.AR)
        val enExplanation = StrategyExplanationFormatter.formatReasons(rec.bestMove!!.reasons, AppLanguage.EN)
        assertTrue(arExplanation.isNotBlank())
        assertTrue(enExplanation.isNotBlank())
    }

    @Test
    fun recommendationEngine_recommendsDrawOrPassWhenNoTileMatches() {
        val playerHand = listOf(DominoTile(0, 1))
        val board = listOf(DominoTile(4, 6))
        val unknown = gameEngine.updateUnknownTiles(playerHand, board)

        val drawState = GameState(
            playerHand = playerHand,
            boardTiles = board,
            leftOpenEnd = 4,
            rightOpenEnd = 6,
            opponentTileCount = 6,
            marketTileCount = unknown.size - 6,
            unknownTiles = unknown,
            drawRule = DrawRule.DRAW_UNTIL_PLAYABLE
        )

        val drawRec = recommendationEngine.recommend(drawState, simulationCount = 120, seed = 7L)
        assertEquals(PlaySide.DRAW, drawRec.bestMove?.move?.side)
        assertTrue(drawRec.bestMove!!.reasons.contains(StrategyReason.MustDrawFromMarket))

        val passState = drawState.copy(drawRule = DrawRule.BLOCK_NO_DRAW)
        val passRec = recommendationEngine.recommend(passState, simulationCount = 120, seed = 7L)
        assertEquals(PlaySide.PASS, passRec.bestMove?.move?.side)
        assertTrue(passRec.bestMove!!.reasons.contains(StrategyReason.MustPassTurn))
    }
}
