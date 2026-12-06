package com.domino.aiassistant.strategy

import com.domino.aiassistant.engine.DominoGameEngine
import com.domino.aiassistant.engine.DominoTile
import com.domino.aiassistant.engine.GameState

/**
 * Exact hypergeometric probability calculator for hidden Double-Six tiles
 * distributed between the opponent's hand and the unseen market pool.
 */
class ProbabilityEngine {

    fun analyzeOpponent(state: GameState): OpponentProfile {
        val pipInfos = computePipProbabilities(state)
        val unknown = state.unknownTiles
        val oppCount = state.opponentTileCount.coerceIn(0, unknown.size)

        val estPoints = if (unknown.isEmpty() || oppCount == 0) {
            0.0
        } else {
            val feasible = filterFeasibleOpponentTiles(unknown, state.opponentPassedOnNumbers, oppCount)
            val avg = feasible.sumOf { it.points }.toDouble() / feasible.size
            avg * oppCount
        }

        val leftProb = state.leftOpenEnd?.let { pipInfos[it]?.opponentHasAtLeastOneProb } ?: 0.0
        val rightProb = state.rightOpenEnd?.let { pipInfos[it]?.opponentHasAtLeastOneProb } ?: 0.0

        val inferredMissing = state.opponentPassedOnNumbers.toMutableSet()
        for ((pip, info) in pipInfos) {
            if (info.remainingCount == 0 || info.opponentHasAtLeastOneProb <= 0.0001) {
                inferredMissing.add(pip)
            }
        }

        return OpponentProfile(
            estimatedMissingPips = inferredMissing,
            pipProbabilities = pipInfos,
            estimatedOpponentTotalPoints = estPoints,
            opponentPlayableOnLeftProb = leftProb,
            opponentPlayableOnRightProb = rightProb
        )
    }

    fun computePipProbabilities(state: GameState): Map<Int, PipProbabilityInfo> {
        val unknown = state.unknownTiles
        val oppCount = state.opponentTileCount.coerceIn(0, unknown.size)
        val marketCount = (unknown.size - oppCount).coerceAtLeast(0)

        val feasibleForOpponent = filterFeasibleOpponentTiles(
            unknownTiles = unknown,
            passedOnPips = state.opponentPassedOnNumbers,
            requiredCount = oppCount
        )

        return (0..6).associateWith { pip ->
            val totalRemainingWithPip = unknown.count { DominoGameEngine.matchesPip(it, pip) }
            val oppMatchingCount = feasibleForOpponent.count { DominoGameEngine.matchesPip(it, pip) }

            val oppProb = if (pip in state.opponentPassedOnNumbers && feasibleForOpponent.size >= oppCount) {
                0.0
            } else {
                hypergeometricAtLeastOne(
                    populationSize = feasibleForOpponent.size,
                    successStates = oppMatchingCount,
                    sampleDraws = oppCount
                )
            }

            // Market draws from total unknown complement
            val marketProb = if (marketCount <= 0) {
                0.0
            } else {
                hypergeometricAtLeastOne(
                    populationSize = unknown.size,
                    successStates = totalRemainingWithPip,
                    sampleDraws = marketCount
                )
            }

            PipProbabilityInfo(
                pip = pip,
                remainingCount = totalRemainingWithPip,
                opponentHasAtLeastOneProb = oppProb,
                marketHasAtLeastOneProb = marketProb
            )
        }
    }

    /**
     * Probability that the opponent holds at least one tile matching either [leftEnd] or [rightEnd].
     */
    fun probabilityOpponentCanPlay(
        state: GameState,
        leftEnd: Int?,
        rightEnd: Int?
    ): Double {
        if (leftEnd == null && rightEnd == null) return if (state.opponentTileCount > 0) 1.0 else 0.0
        val unknown = state.unknownTiles
        val oppCount = state.opponentTileCount.coerceIn(0, unknown.size)
        if (oppCount == 0 || unknown.isEmpty()) return 0.0

        val feasible = filterFeasibleOpponentTiles(unknown, state.opponentPassedOnNumbers, oppCount)
        val matchingCount = feasible.count { tile ->
            (leftEnd != null && DominoGameEngine.matchesPip(tile, leftEnd)) ||
                (rightEnd != null && DominoGameEngine.matchesPip(tile, rightEnd))
        }
        return hypergeometricAtLeastOne(
            populationSize = feasible.size,
            successStates = matchingCount,
            sampleDraws = oppCount
        )
    }

    /**
     * Exact hypergeometric P(X >= 1) = 1 - C(N - K, n) / C(N, n).
     */
    fun hypergeometricAtLeastOne(
        populationSize: Int,
        successStates: Int,
        sampleDraws: Int
    ): Double {
        if (populationSize <= 0 || successStates <= 0 || sampleDraws <= 0) return 0.0
        if (sampleDraws > populationSize - successStates) return 1.0

        var probZero = 1.0
        val failures = populationSize - successStates
        for (i in 0 until sampleDraws) {
            probZero *= (failures - i).toDouble() / (populationSize - i).toDouble()
        }
        return (1.0 - probZero).coerceIn(0.0, 1.0)
    }

    companion object {
        fun filterFeasibleOpponentTiles(
            unknownTiles: List<DominoTile>,
            passedOnPips: Set<Int>,
            requiredCount: Int
        ): List<DominoTile> {
            if (passedOnPips.isEmpty()) return unknownTiles
            val strict = unknownTiles.filter { tile ->
                tile.left !in passedOnPips && tile.right !in passedOnPips
            }
            return if (strict.size >= requiredCount) strict else unknownTiles
        }
    }
}
