package com.domino.aiassistant.engine

import com.domino.aiassistant.vision.DetectedDominoTile
import com.domino.aiassistant.vision.ExtractedVisionState
import com.domino.aiassistant.vision.TileOrientation
import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DominoGameEngineTest {

    private val engine = DominoGameEngine()

    @Test
    fun generateAllTiles_produces28UniqueDoubleSixTiles() {
        val tiles = engine.generateAllTiles()
        assertEquals(28, tiles.size)
        assertEquals(28, tiles.map { it.id }.toSet().size)
        // Standard Double-Six total pip count: sum_{a=0..6, b=a..6} (a + b) = 168
        assertEquals(168, engine.calculateRemainingPoints(tiles))
        assertTrue(tiles.any { it.id == "0|0" })
        assertTrue(tiles.any { it.id == "6|6" })
    }

    @Test
    fun playableMoves_handlesEmptyDistinctAndEqualEnds() {
        val hand = listOf(DominoTile(2, 5), DominoTile(1, 6), DominoTile(3, 3))

        // Empty board -> every tile playable on CENTER
        val emptyState = GameState(
            playerHand = hand,
            boardTiles = emptyList(),
            leftOpenEnd = null,
            rightOpenEnd = null,
            unknownTiles = engine.updateUnknownTiles(hand, emptyList())
        )
        val centerMoves = engine.getPlayableMoves(emptyState)
        assertEquals(3, centerMoves.size)
        assertTrue(centerMoves.all { it.side == PlaySide.CENTER })

        // Distinct ends [5 | 1] -> 2|5 on LEFT (leaves [2|1]), 1|6 on RIGHT (leaves [5|6])
        val distinctState = GameState(
            playerHand = hand,
            boardTiles = listOf(DominoTile(1, 5)),
            leftOpenEnd = 5,
            rightOpenEnd = 1,
            unknownTiles = engine.updateUnknownTiles(hand, listOf(DominoTile(1, 5)))
        )
        val distinctMoves = engine.getPlayableMoves(distinctState)
        assertEquals(2, distinctMoves.size)
        val leftMove = distinctMoves.first { it.side == PlaySide.LEFT }
        assertEquals("2|5", leftMove.tile?.id)
        assertEquals(2, leftMove.resultingLeftOpenEnd)
        assertEquals(1, leftMove.resultingRightOpenEnd)

        val rightMove = distinctMoves.first { it.side == PlaySide.RIGHT }
        assertEquals("1|6", rightMove.tile?.id)
        assertEquals(5, rightMove.resultingLeftOpenEnd)
        assertEquals(6, rightMove.resultingRightOpenEnd)

        // Equal ends [2 | 2] -> strategic deduplication yields 1 LEFT move unless symmetric requested
        val equalState = GameState(
            playerHand = hand,
            boardTiles = listOf(DominoTile(2, 4), DominoTile(2, 4)),
            leftOpenEnd = 2,
            rightOpenEnd = 2,
            unknownTiles = engine.updateUnknownTiles(hand, listOf(DominoTile(2, 4)))
        )
        assertEquals(1, engine.getPlayableMoves(equalState, includeSymmetricEnds = false).size)
        assertEquals(2, engine.getPlayableMoves(equalState, includeSymmetricEnds = true).size)
    }

    @Test
    fun drawRules_enforcedCorrectlyAcrossAllThreeModes() {
        val hand = listOf(DominoTile(0, 1))
        val board = listOf(DominoTile(5, 6))
        val unknown = engine.updateUnknownTiles(hand, board)

        val drawUntilPlayable = GameState(
            playerHand = hand,
            boardTiles = board,
            leftOpenEnd = 5,
            rightOpenEnd = 6,
            opponentTileCount = 6,
            marketTileCount = unknown.size - 6,
            unknownTiles = unknown,
            drawRule = DrawRule.DRAW_UNTIL_PLAYABLE
        )
        val moves1 = engine.getPlayableMoves(drawUntilPlayable)
        assertEquals(listOf(PlaySide.DRAW), moves1.map { it.side })
        assertFalse(engine.validateMove(drawUntilPlayable, DominoMove(side = PlaySide.PASS)).isValid)

        // Draw one tile that still doesn't match -> under DRAW_ONE, player must PASS next
        val drawOneState = drawUntilPlayable.copy(drawRule = DrawRule.DRAW_ONE)
        val afterOneDraw = engine.applyMove(
            drawOneState,
            DominoMove(side = PlaySide.DRAW),
            actor = MoveActor.PLAYER,
            drawnTile = DominoTile(2, 3)
        )
        assertEquals(2, afterOneDraw.playerHand.size)
        assertEquals(unknown.size - 6 - 1, afterOneDraw.marketTileCount)
        assertTrue(afterOneDraw.playerPassedOnNumbers.containsAll(setOf(5, 6)))
        assertEquals(listOf(PlaySide.PASS), engine.getPlayableMoves(afterOneDraw).map { it.side })

        // Under BLOCK_NO_DRAW, no draw is permitted -> immediate PASS
        val blockState = drawUntilPlayable.copy(drawRule = DrawRule.BLOCK_NO_DRAW)
        assertEquals(listOf(PlaySide.PASS), engine.getPlayableMoves(blockState).map { it.side })
        assertFalse(engine.validateMove(blockState, DominoMove(side = PlaySide.DRAW)).isValid)
    }

    @Test
    fun applyMove_tracksOpenEndsAndDetectsPlayerEmptyHandWin() {
        val playerHand = listOf(DominoTile(3, 6), DominoTile(2, 4))
        val initialUnknown = engine.updateUnknownTiles(playerHand, emptyList())
        var state = GameState(
            playerHand = playerHand,
            boardTiles = emptyList(),
            leftOpenEnd = null,
            rightOpenEnd = null,
            opponentTileCount = 2,
            marketTileCount = initialUnknown.size - 2,
            unknownTiles = initialUnknown
        )

        // 1. Player opens CENTER with 3|6 -> ends [3 | 6]
        state = engine.applyMove(state, DominoMove(DominoTile(3, 6), PlaySide.CENTER), MoveActor.PLAYER)
        assertEquals(3, state.leftOpenEnd)
        assertEquals(6, state.rightOpenEnd)
        assertEquals(1, state.playerHand.size)
        assertEquals(28, state.playerHand.size + state.boardTiles.size + state.unknownTiles.size)

        // 2. Opponent plays 2|3 on LEFT -> ends [2 | 6]
        state = engine.applyMove(state, DominoMove(DominoTile(2, 3), PlaySide.LEFT), MoveActor.OPPONENT)
        assertEquals(2, state.leftOpenEnd)
        assertEquals(6, state.rightOpenEnd)
        assertEquals(1, state.opponentTileCount)

        // Illegal move check: 2|4 does not match RIGHT (6)
        assertFalse(engine.validateMove(state, DominoMove(DominoTile(2, 4), PlaySide.RIGHT), MoveActor.PLAYER).isValid)

        // 3. Player plays last tile 2|4 on LEFT -> empties hand and wins!
        state = engine.applyMove(state, DominoMove(DominoTile(2, 4), PlaySide.LEFT), MoveActor.PLAYER)
        assertEquals(SessionStatus.WON, state.status)
        assertEquals(GameEndReason.PLAYER_EMPTY_HAND, state.endReason)
        assertEquals(0, state.playerPoints)
    }

    @Test
    fun detectGameEnd_blockedGame_awardsWinToLowestRemainingPoints() {
        // Closed market (0), 2 consecutive passes, player has 0|0 (0 pts), opponent has higher points in unknownTiles
        val playerHand = listOf(DominoTile(0, 0))
        val board = listOf(DominoTile(1, 2), DominoTile(2, 3), DominoTile(3, 4))
        val unknown = engine.updateUnknownTiles(playerHand, board)

        val stateBeforeSecondPass = GameState(
            playerHand = playerHand,
            boardTiles = board,
            leftOpenEnd = 1,
            rightOpenEnd = 4,
            opponentTileCount = unknown.size,
            marketTileCount = 0,
            unknownTiles = unknown,
            consecutivePasses = 1,
            drawRule = DrawRule.BLOCK_NO_DRAW
        )

        val blocked = engine.applyMove(stateBeforeSecondPass, DominoMove(side = PlaySide.PASS), MoveActor.OPPONENT)
        assertEquals(SessionStatus.WON, blocked.status)
        assertEquals(GameEndReason.BLOCKED_PLAYER_WIN, blocked.endReason)
    }

    @Test
    fun gameStateTracker_infersDrawsAndOpponentPlaysAcrossFrames() {
        val tracker = GameStateTracker(engine)
        val settings = AssistantSettings(playerCount = 2, initialTilesPerPlayer = 7, drawRule = DrawRule.DRAW_UNTIL_PLAYABLE)

        val frame1 = makeVisionState(
            hand = listOf(DominoTile(0, 1), DominoTile(0, 2)),
            board = listOf(DominoTile(5, 6)),
            leftEnd = 5,
            rightEnd = 6
        )
        val state1 = tracker.processVisionState(frame1, settings)!!
        assertEquals(7, state1.opponentTileCount)
        assertEquals(28 - 2 - 1 - 7, state1.marketTileCount)

        // Frame 2: Player couldn't match [5|6], drew 4|5 from market -> hand increased by 1, board unchanged
        val frame2 = makeVisionState(
            hand = listOf(DominoTile(0, 1), DominoTile(0, 2), DominoTile(4, 5)),
            board = listOf(DominoTile(5, 6)),
            leftEnd = 5,
            rightEnd = 6
        )
        val state2 = tracker.processVisionState(frame2, settings)!!
        assertEquals(1, state2.drawnByPlayerCount)
        assertEquals(state1.marketTileCount - 1, state2.marketTileCount)
        assertTrue(state2.playerPassedOnNumbers.containsAll(setOf(5, 6)))

        // Frame 3: Player played 4|5 on LEFT -> ends [4|6], AND opponent also played 3|6 on RIGHT -> ends [4|3]
        val frame3 = makeVisionState(
            hand = listOf(DominoTile(0, 1), DominoTile(0, 2)),
            board = listOf(DominoTile(4, 5), DominoTile(5, 6), DominoTile(3, 6)),
            leftEnd = 4,
            rightEnd = 3
        )
        val state3 = tracker.processVisionState(frame3, settings)!!
        assertEquals(6, state3.opponentTileCount)
        assertEquals(28, state3.playerHand.size + state3.boardTiles.size + state3.opponentTileCount + state3.marketTileCount)
    }

    private fun makeVisionState(
        hand: List<DominoTile>,
        board: List<DominoTile>,
        leftEnd: Int?,
        rightEnd: Int?
    ): ExtractedVisionState {
        return ExtractedVisionState(
            isGameScreen = true,
            screenConfidence = 0.95f,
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
