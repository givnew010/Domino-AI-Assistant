package com.domino.aiassistant.strategy

import com.domino.aiassistant.engine.DominoGameEngine
import com.domino.aiassistant.engine.DominoMove
import com.domino.aiassistant.engine.DominoTile
import com.domino.aiassistant.engine.GameState
import com.domino.aiassistant.engine.PlaySide
import kotlin.math.max
import kotlin.math.min

data class MinimaxMoveResult(
    val move: DominoMove,
    val exactScore: Int,
    val winProbability: Float,
    val expectedScoreDiff: Double,
    val nodesEvaluated: Int
)

/**
 * Exact Alpha-Beta Minimax solver for perfect-information endgames
 * (when marketTileCount == 0 and opponent holds all unknownTiles).
 */
class MinimaxSolver(
    private val timeBudgetMs: Long = 180L
) {

    fun canSolveExact(state: GameState): Boolean {
        if (state.marketTileCount != 0) return false
        if (state.unknownTiles.size != state.opponentTileCount) return false
        val totalRemaining = state.playerHand.size + state.opponentTileCount
        return totalRemaining in 1..12
    }

    fun evaluateMoves(
        state: GameState,
        candidateMoves: List<DominoMove>
    ): List<MinimaxMoveResult> {
        if (!canSolveExact(state) || candidateMoves.isEmpty()) return emptyList()

        val oppHand = state.unknownTiles
        val deadlineNs = System.nanoTime() + timeBudgetMs * 1_000_000L
        var nodes = 0

        fun alphabeta(
            playerHand: List<DominoTile>,
            opponentHand: List<DominoTile>,
            leftEnd: Int?,
            rightEnd: Int?,
            isPlayerTurn: Boolean,
            consecutivePasses: Int,
            alphaInitial: Int,
            betaInitial: Int
        ): Int {
            nodes++
            if (playerHand.isEmpty()) {
                return WIN_BONUS + opponentHand.sumOf { it.points }
            }
            if (opponentHand.isEmpty()) {
                return -WIN_BONUS - playerHand.sumOf { it.points }
            }
            if (consecutivePasses >= 2) {
                val pPts = playerHand.sumOf { it.points }
                val oPts = opponentHand.sumOf { it.points }
                return when {
                    pPts < oPts -> WIN_BONUS + (oPts - pPts)
                    pPts > oPts -> -WIN_BONUS - (pPts - oPts)
                    else -> 0
                }
            }
            if (nodes and 511 == 0 && System.nanoTime() >= deadlineNs) {
                // Fast bounded fallback evaluation
                return (opponentHand.sumOf { it.points } - playerHand.sumOf { it.points }) * 2
            }

            val currentHand = if (isPlayerTurn) playerHand else opponentHand
            val moves = generateOrderedMoves(currentHand, leftEnd, rightEnd)

            var alpha = alphaInitial
            var beta = betaInitial

            if (moves.isEmpty()) {
                return alphabeta(
                    playerHand = playerHand,
                    opponentHand = opponentHand,
                    leftEnd = leftEnd,
                    rightEnd = rightEnd,
                    isPlayerTurn = !isPlayerTurn,
                    consecutivePasses = consecutivePasses + 1,
                    alphaInitial = alpha,
                    betaInitial = beta
                )
            }

            if (isPlayerTurn) {
                var best = Int.MIN_VALUE
                for (move in moves) {
                    val played = move.tile!!
                    val nextPlayer = playerHand.filterNot { it.id == played.id }
                    val score = alphabeta(
                        playerHand = nextPlayer,
                        opponentHand = opponentHand,
                        leftEnd = move.resultingLeftOpenEnd,
                        rightEnd = move.resultingRightOpenEnd,
                        isPlayerTurn = false,
                        consecutivePasses = 0,
                        alphaInitial = alpha,
                        betaInitial = beta
                    )
                    best = max(best, score)
                    alpha = max(alpha, best)
                    if (beta <= alpha) break
                }
                return best
            } else {
                var best = Int.MAX_VALUE
                for (move in moves) {
                    val played = move.tile!!
                    val nextOpp = opponentHand.filterNot { it.id == played.id }
                    val score = alphabeta(
                        playerHand = playerHand,
                        opponentHand = nextOpp,
                        leftEnd = move.resultingLeftOpenEnd,
                        rightEnd = move.resultingRightOpenEnd,
                        isPlayerTurn = true,
                        consecutivePasses = 0,
                        alphaInitial = alpha,
                        betaInitial = beta
                    )
                    best = min(best, score)
                    beta = min(beta, best)
                    if (beta <= alpha) break
                }
                return best
            }
        }

        return candidateMoves.map { move ->
            val nodesBefore = nodes
            val value = if (move.side == PlaySide.PASS) {
                alphabeta(
                    playerHand = state.playerHand,
                    opponentHand = oppHand,
                    leftEnd = state.leftOpenEnd,
                    rightEnd = state.rightOpenEnd,
                    isPlayerTurn = false,
                    consecutivePasses = state.consecutivePasses + 1,
                    alphaInitial = Int.MIN_VALUE / 2,
                    betaInitial = Int.MAX_VALUE / 2
                )
            } else {
                val played = move.tile!!
                val remainingHand = state.playerHand.filterNot { it.id == played.id }
                alphabeta(
                    playerHand = remainingHand,
                    opponentHand = oppHand,
                    leftEnd = move.resultingLeftOpenEnd,
                    rightEnd = move.resultingRightOpenEnd,
                    isPlayerTurn = false,
                    consecutivePasses = 0,
                    alphaInitial = Int.MIN_VALUE / 2,
                    betaInitial = Int.MAX_VALUE / 2
                )
            }
            val winProb = when {
                value > 0 -> 1.0f
                value < 0 -> 0.0f
                else -> 0.5f
            }
            val scoreDiff = when {
                value >= WIN_BONUS -> (value - WIN_BONUS).toDouble()
                value <= -WIN_BONUS -> (value + WIN_BONUS).toDouble()
                else -> 0.0
            }
            MinimaxMoveResult(
                move = move,
                exactScore = value,
                winProbability = winProb,
                expectedScoreDiff = scoreDiff,
                nodesEvaluated = nodes - nodesBefore
            )
        }
    }

    private fun generateOrderedMoves(
        hand: List<DominoTile>,
        leftEnd: Int?,
        rightEnd: Int?
    ): List<DominoMove> {
        val result = ArrayList<DominoMove>(hand.size * 2)
        if (leftEnd == null && rightEnd == null) {
            for (tile in hand) {
                result += DominoMove(tile, PlaySide.CENTER, null, tile.left, tile.right)
            }
        } else {
            val equalEnds = leftEnd != null && rightEnd != null && leftEnd == rightEnd
            for (tile in hand) {
                if (leftEnd != null && DominoGameEngine.matchesPip(tile, leftEnd)) {
                    result += DominoMove(
                        tile = tile,
                        side = PlaySide.LEFT,
                        matchedEnd = leftEnd,
                        resultingLeftOpenEnd = DominoGameEngine.otherEnd(tile, leftEnd),
                        resultingRightOpenEnd = rightEnd
                    )
                }
                if (rightEnd != null && DominoGameEngine.matchesPip(tile, rightEnd) && !equalEnds) {
                    result += DominoMove(
                        tile = tile,
                        side = PlaySide.RIGHT,
                        matchedEnd = rightEnd,
                        resultingLeftOpenEnd = leftEnd,
                        resultingRightOpenEnd = DominoGameEngine.otherEnd(tile, rightEnd)
                    )
                }
            }
        }
        // Alpha-beta ordering: play high-point tiles first
        result.sortByDescending { it.tile?.points ?: 0 }
        return result
    }

    companion object {
        private const val WIN_BONUS = 1_000
    }
}
