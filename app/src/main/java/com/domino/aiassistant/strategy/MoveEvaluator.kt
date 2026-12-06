package com.domino.aiassistant.strategy

import com.domino.aiassistant.engine.DominoGameEngine
import com.domino.aiassistant.engine.DominoMove
import com.domino.aiassistant.engine.GameState
import com.domino.aiassistant.engine.PlaySide

/**
 * Evaluates each candidate move by combining simulation/minimax win rates with
 * static Double-Six positional heuristics (pip shedding, hand flexibility,
 * double safety, and opponent block probability).
 */
class MoveEvaluator(
    private val probabilityEngine: ProbabilityEngine = ProbabilityEngine(),
    private val weights: StrategyWeights = StrategyWeights()
) {

    fun evaluateCandidate(
        state: GameState,
        move: DominoMove,
        winProbability: Float,
        expectedScoreDiff: Double,
        opponentProfile: OpponentProfile,
        isExactMinimax: Boolean,
        isOnlyMove: Boolean
    ): EvaluatedMove {
        if (!move.isPlayTile) {
            val reasons = when (move.side) {
                PlaySide.DRAW -> listOf(StrategyReason.MustDrawFromMarket)
                PlaySide.PASS -> listOf(StrategyReason.MustPassTurn)
                else -> listOf(StrategyReason.OnlyLegalMove)
            }
            return EvaluatedMove(
                move = move,
                compositeScore = (winProbability * 100.0).coerceIn(0.0, 100.0),
                winProbability = winProbability,
                expectedScoreDiff = expectedScoreDiff,
                pointsReduced = 0,
                handDiversityCount = countUniquePips(state.playerHand),
                opponentBlockProbability = 0f,
                reasons = reasons
            )
        }

        val tile = move.tile!!
        val remainingHand = state.playerHand.filterNot { it.id == tile.id }
        val pointsReduced = tile.points
        val diversityCount = countUniquePips(remainingHand)

        val nextLeft = move.resultingLeftOpenEnd
        val nextRight = move.resultingRightOpenEnd
        val oppCanPlayProb = probabilityEngine.probabilityOpponentCanPlay(state, nextLeft, nextRight)
        val blockProb = (1.0 - oppCanPlayProb).coerceIn(0.0, 1.0)

        // Sub-scores normalized to 0..1
        val winNorm = winProbability.toDouble().coerceIn(0.0, 1.0)
        val pointsNorm = (pointsReduced / 12.0).coerceIn(0.0, 1.0)
        val selfMatchesEnds = remainingHand.count {
            (nextLeft != null && DominoGameEngine.matchesPip(it, nextLeft)) ||
                (nextRight != null && DominoGameEngine.matchesPip(it, nextRight))
        }
        val diversityNorm = ((diversityCount / 6.0) * 0.65 + (selfMatchesEnds.coerceAtMost(4) / 4.0) * 0.35)
            .coerceIn(0.0, 1.0)

        val doubleSafetyNorm = if (tile.isDouble) {
            val supportCount = remainingHand.count { DominoGameEngine.matchesPip(it, tile.left) }
            if (supportCount == 0) 1.0 else 0.72
        } else {
            0.35
        }

        val scoreUnit = if (isExactMinimax) {
            // Exact Minimax win/loss dominates; use heuristics only as tie-breakers!
            winNorm * 0.88 +
                ((expectedScoreDiff.coerceIn(-40.0, 40.0) + 40.0) / 80.0) * 0.08 +
                pointsNorm * 0.04
        } else {
            winNorm * weights.winRateWeight +
                pointsNorm * weights.pointsReductionWeight +
                diversityNorm * weights.handFlexibilityWeight +
                blockProb * weights.opponentBlockWeight +
                doubleSafetyNorm * weights.doubleSafetyWeight
        }

        val reasons = buildReasons(
            move = move,
            winProbability = winProbability,
            blockProb = blockProb,
            pointsReduced = pointsReduced,
            diversityCount = diversityCount,
            opponentProfile = opponentProfile,
            isExactMinimax = isExactMinimax,
            isOnlyMove = isOnlyMove
        )

        return EvaluatedMove(
            move = move,
            compositeScore = (scoreUnit * 100.0).coerceIn(0.0, 100.0),
            winProbability = winProbability,
            expectedScoreDiff = expectedScoreDiff,
            pointsReduced = pointsReduced,
            handDiversityCount = diversityCount,
            opponentBlockProbability = blockProb.toFloat(),
            reasons = reasons
        )
    }

    private fun buildReasons(
        move: DominoMove,
        winProbability: Float,
        blockProb: Double,
        pointsReduced: Int,
        diversityCount: Int,
        opponentProfile: OpponentProfile,
        isExactMinimax: Boolean,
        isOnlyMove: Boolean
    ): List<StrategyReason> {
        val reasons = mutableListOf<StrategyReason>()
        val tile = move.tile!!
        if (isOnlyMove) {
            reasons += StrategyReason.OnlyLegalMove
        }
        if (isExactMinimax) {
            reasons += StrategyReason.ExactEndgameSolved
        }
        val winPct = (winProbability * 100f).toInt()
        if (winPct >= 55) {
            reasons += StrategyReason.HighWinRate(winPct)
        }
        val blockPct = (blockProb * 100.0).toInt()
        if (blockPct >= 45) {
            reasons += StrategyReason.ForcesOpponentBlock(blockPct)
        }
        val weakPip = listOfNotNull(move.resultingLeftOpenEnd, move.resultingRightOpenEnd)
            .firstOrNull { it in opponentProfile.estimatedMissingPips }
        if (weakPip != null) {
            reasons += StrategyReason.ExploitsWeakOpponentPip(weakPip)
        }
        if (tile.isDouble && tile.left >= 3) {
            reasons += StrategyReason.ClearsDangerousDouble(tile.left)
        } else if (pointsReduced >= 8) {
            reasons += StrategyReason.ShedsHeavyPoints(pointsReduced)
        }
        if (diversityCount >= 3) {
            reasons += StrategyReason.PreservesHandDiversity(diversityCount)
        }
        if (reasons.isEmpty()) {
            reasons += StrategyReason.HighWinRate(winPct)
        }
        return reasons.take(3)
    }

    private fun countUniquePips(tiles: List<com.domino.aiassistant.engine.DominoTile>): Int {
        val seen = BooleanArray(7)
        for (t in tiles) {
            seen[t.left] = true
            seen[t.right] = true
        }
        return seen.count { it }
    }
}
