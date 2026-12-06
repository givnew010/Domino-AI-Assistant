package com.domino.aiassistant.strategy

import com.domino.aiassistant.engine.DominoGameEngine
import com.domino.aiassistant.engine.DominoMove
import com.domino.aiassistant.engine.DominoTile
import com.domino.aiassistant.engine.GameState
import com.domino.aiassistant.engine.PlaySide
import kotlin.random.Random

/**
 * Samples consistent hidden-tile worlds (opponent hand + market deck) conditioned on
 * observed opponent passes and provides a tactical rollout policy for opponent simulation.
 */
class OpponentAnalysis(
    private val gameEngine: DominoGameEngine = DominoGameEngine()
) {

    /**
     * Samples a consistent split of [GameState.unknownTiles] into:
     * - Opponent hand (size = opponentTileCount)
     * - Remaining market pile (size = unknownTiles.size - opponentTileCount)
     * Respects [GameState.opponentPassedOnNumbers] when mathematically feasible.
     */
    fun sampleOpponentAndMarket(
        state: GameState,
        random: Random
    ): Pair<List<DominoTile>, MutableList<DominoTile>> {
        val unknown = state.unknownTiles
        val oppCount = state.opponentTileCount.coerceIn(0, unknown.size)
        if (oppCount == 0) {
            val shuffledMarket = unknown.toMutableList()
            shuffledMarket.shuffle(random)
            return emptyList<DominoTile>() to shuffledMarket
        }

        val passed = state.opponentPassedOnNumbers
        val strictCandidates = if (passed.isEmpty()) {
            unknown
        } else {
            unknown.filter { it.left !in passed && it.right !in passed }
        }

        return if (strictCandidates.size >= oppCount) {
            val oppPool = strictCandidates.toMutableList()
            oppPool.shuffle(random)
            val oppHand = oppPool.take(oppCount)
            val oppIds = oppHand.map { it.id }.toSet()
            val market = unknown.filter { it.id !in oppIds }.toMutableList()
            market.shuffle(random)
            oppHand to market
        } else {
            // Soft constraint fallback when opponent subsequently drew after passing
            val shuffled = unknown.toMutableList()
            shuffled.shuffle(random)
            val oppHand = shuffled.take(oppCount)
            val market = shuffled.drop(oppCount).toMutableList()
            oppHand to market
        }
    }

    /**
     * Tactical rollout policy for simulated players (used in Monte Carlo rollouts).
     * Prefers moves that shed heavy pip weights, keep pip diversity, and target weak opponent pips.
     */
    fun selectTacticalRolloutMove(
        hand: List<DominoTile>,
        leftEnd: Int?,
        rightEnd: Int?,
        avoidPips: Set<Int>,
        random: Random
    ): DominoMove? {
        val legal = mutableListOf<DominoMove>()
        if (leftEnd == null && rightEnd == null) {
            hand.forEach { t ->
                legal += DominoMove(t, PlaySide.CENTER, null, t.left, t.right)
            }
        } else {
            val sameEnds = leftEnd != null && rightEnd != null && leftEnd == rightEnd
            for (t in hand) {
                if (leftEnd != null && DominoGameEngine.matchesPip(t, leftEnd)) {
                    legal += DominoMove(t, PlaySide.LEFT, leftEnd, DominoGameEngine.otherEnd(t, leftEnd), rightEnd)
                }
                if (rightEnd != null && DominoGameEngine.matchesPip(t, rightEnd) && !sameEnds) {
                    legal += DominoMove(t, PlaySide.RIGHT, rightEnd, leftEnd, DominoGameEngine.otherEnd(t, rightEnd))
                }
            }
        }
        if (legal.isEmpty()) return null
        if (legal.size == 1) return legal[0]

        // 85% tactical greed + 15% exploration to avoid deterministic blind spots in PIMC
        if (random.nextDouble() < 0.15) {
            return legal[random.nextInt(legal.size)]
        }

        val pipCounts = IntArray(7)
        for (t in hand) {
            pipCounts[t.left]++
            if (t.right != t.left) pipCounts[t.right]++
        }

        var bestMove = legal[0]
        var bestScore = Double.NEGATIVE_INFINITY
        for (m in legal) {
            val tile = m.tile!!
            var score = tile.points * 1.3
            if (tile.isDouble) score += 3.0
            val newEnd = if (m.side == PlaySide.LEFT) m.resultingLeftOpenEnd else m.resultingRightOpenEnd
            if (newEnd != null) {
                score += pipCounts[newEnd] * 1.4
                if (newEnd in avoidPips) score += 4.5
            }
            if (score > bestScore) {
                bestScore = score
                bestMove = m
            }
        }
        return bestMove
    }
}
