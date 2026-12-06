package com.domino.aiassistant.strategy

import com.domino.aiassistant.engine.DominoMove

enum class StrategyMode {
    FORCED_MOVE,
    EXACT_MINIMAX,
    MONTE_CARLO
}

data class StrategyWeights(
    val winRateWeight: Double = 0.48,
    val pointsReductionWeight: Double = 0.16,
    val handFlexibilityWeight: Double = 0.14,
    val opponentBlockWeight: Double = 0.14,
    val doubleSafetyWeight: Double = 0.08
)

sealed interface StrategyReason {
    data class HighWinRate(val winPct: Int) : StrategyReason
    data class ForcesOpponentBlock(val blockPct: Int) : StrategyReason
    data class ShedsHeavyPoints(val points: Int) : StrategyReason
    data class PreservesHandDiversity(val coveredPips: Int) : StrategyReason
    data class ClearsDangerousDouble(val pip: Int) : StrategyReason
    data class ExploitsWeakOpponentPip(val pip: Int) : StrategyReason
    data object OnlyLegalMove : StrategyReason
    data object MustDrawFromMarket : StrategyReason
    data object MustPassTurn : StrategyReason
    data object ExactEndgameSolved : StrategyReason
}

data class PipProbabilityInfo(
    val pip: Int,
    val remainingCount: Int,
    val opponentHasAtLeastOneProb: Double,
    val marketHasAtLeastOneProb: Double
)

data class OpponentProfile(
    val estimatedMissingPips: Set<Int>,
    val pipProbabilities: Map<Int, PipProbabilityInfo>,
    val estimatedOpponentTotalPoints: Double,
    val opponentPlayableOnLeftProb: Double,
    val opponentPlayableOnRightProb: Double
)

data class EvaluatedMove(
    val move: DominoMove,
    val compositeScore: Double,
    val winProbability: Float,
    val expectedScoreDiff: Double,
    val pointsReduced: Int,
    val handDiversityCount: Int,
    val opponentBlockProbability: Float,
    val reasons: List<StrategyReason>
)

data class StrategyRecommendation(
    val bestMove: EvaluatedMove?,
    val alternatives: List<EvaluatedMove> = emptyList(),
    val opponentProfile: OpponentProfile,
    val mode: StrategyMode,
    val simulationsRun: Int,
    val confidence: Float,
    val computationTimeMs: Long,
    val gameStateTimestampMs: Long
)
