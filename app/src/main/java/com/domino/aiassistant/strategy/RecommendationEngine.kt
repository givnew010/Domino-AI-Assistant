package com.domino.aiassistant.strategy

import com.domino.aiassistant.engine.DominoGameEngine
import com.domino.aiassistant.engine.GameState
import com.domino.aiassistant.engine.SessionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

object StrategyStateHolder {
    private val _state = MutableStateFlow<StrategyRecommendation?>(null)
    val state: StateFlow<StrategyRecommendation?> = _state.asStateFlow()

    fun update(recommendation: StrategyRecommendation?) {
        _state.value = recommendation
    }

    fun reset() {
        _state.value = null
    }
}

/**
 * Top-level Strategic Recommendation Engine combining:
 * 1. Exact hypergeometric opponent/market probability analysis
 * 2. Exact Alpha-Beta Minimax solving for empty-market endgames
 * 3. Determinized Monte Carlo (PIMC) rollouts with Common Random Numbers
 * 4. Multi-factor positional move evaluation and calibrated confidence scoring
 */
class RecommendationEngine(
    private val gameEngine: DominoGameEngine = DominoGameEngine(),
    private val probabilityEngine: ProbabilityEngine = ProbabilityEngine(),
    private val opponentAnalysis: OpponentAnalysis = OpponentAnalysis(gameEngine),
    private val minimaxSolver: MinimaxSolver = MinimaxSolver(),
    private val monteCarloEngine: MonteCarloEngine = MonteCarloEngine(opponentAnalysis),
    private val moveEvaluator: MoveEvaluator = MoveEvaluator(probabilityEngine)
) {

    fun recommend(
        gameState: GameState,
        simulationCount: Int = 500,
        seed: Long? = null
    ): StrategyRecommendation {
        val startNs = System.nanoTime()
        val opponentProfile = probabilityEngine.analyzeOpponent(gameState)

        if (gameState.status != SessionStatus.ACTIVE) {
            return StrategyRecommendation(
                bestMove = null,
                alternatives = emptyList(),
                opponentProfile = opponentProfile,
                mode = StrategyMode.FORCED_MOVE,
                simulationsRun = 0,
                confidence = 1f,
                computationTimeMs = elapsedMs(startNs),
                gameStateTimestampMs = gameState.timestampMs
            )
        }

        val candidates = gameEngine.getPlayableMoves(gameState)
        if (candidates.isEmpty()) {
            return StrategyRecommendation(
                bestMove = null,
                alternatives = emptyList(),
                opponentProfile = opponentProfile,
                mode = StrategyMode.FORCED_MOVE,
                simulationsRun = 0,
                confidence = 0f,
                computationTimeMs = elapsedMs(startNs),
                gameStateTimestampMs = gameState.timestampMs
            )
        }

        if (candidates.size == 1) {
            val single = candidates.first()
            val canExact = minimaxSolver.canSolveExact(gameState)
            val evaluated = if (canExact) {
                val exact = minimaxSolver.evaluateMoves(gameState, candidates).first()
                moveEvaluator.evaluateCandidate(
                    state = gameState,
                    move = single,
                    winProbability = exact.winProbability,
                    expectedScoreDiff = exact.expectedScoreDiff,
                    opponentProfile = opponentProfile,
                    isExactMinimax = true,
                    isOnlyMove = true
                )
            } else {
                val sims = simulationCount.coerceIn(60, 200)
                val mcResult = monteCarloEngine.simulateMoves(gameState, candidates, sims, seed)[single]
                moveEvaluator.evaluateCandidate(
                    state = gameState,
                    move = single,
                    winProbability = mcResult?.winProbability ?: 0.5f,
                    expectedScoreDiff = mcResult?.expectedScoreDiff ?: 0.0,
                    opponentProfile = opponentProfile,
                    isExactMinimax = false,
                    isOnlyMove = true
                )
            }
            return StrategyRecommendation(
                bestMove = evaluated,
                alternatives = emptyList(),
                opponentProfile = opponentProfile,
                mode = if (canExact) StrategyMode.EXACT_MINIMAX else StrategyMode.FORCED_MOVE,
                simulationsRun = if (canExact) 0 else simulationCount.coerceIn(60, 200),
                confidence = 1.0f,
                computationTimeMs = elapsedMs(startNs),
                gameStateTimestampMs = gameState.timestampMs
            )
        }

        val evaluatedMoves: List<EvaluatedMove>
        val modeUsed: StrategyMode
        val totalSimulationsExecuted: Int

        if (minimaxSolver.canSolveExact(gameState)) {
            modeUsed = StrategyMode.EXACT_MINIMAX
            val exactResults = minimaxSolver.evaluateMoves(gameState, candidates)
            totalSimulationsExecuted = exactResults.sumOf { it.nodesEvaluated }
            evaluatedMoves = exactResults.map { res ->
                moveEvaluator.evaluateCandidate(
                    state = gameState,
                    move = res.move,
                    winProbability = res.winProbability,
                    expectedScoreDiff = res.expectedScoreDiff,
                    opponentProfile = opponentProfile,
                    isExactMinimax = true,
                    isOnlyMove = false
                )
            }.sortedByDescending { it.compositeScore }
        } else {
            modeUsed = StrategyMode.MONTE_CARLO
            val mcResults = monteCarloEngine.simulateMoves(
                state = gameState,
                candidateMoves = candidates,
                totalSimulations = simulationCount.coerceAtLeast(60),
                seed = seed
            )
            totalSimulationsExecuted = mcResults.values.sumOf { it.simulationsExecuted }
            evaluatedMoves = candidates.map { move ->
                val res = mcResults[move]
                moveEvaluator.evaluateCandidate(
                    state = gameState,
                    move = move,
                    winProbability = res?.winProbability ?: 0.5f,
                    expectedScoreDiff = res?.expectedScoreDiff ?: 0.0,
                    opponentProfile = opponentProfile,
                    isExactMinimax = false,
                    isOnlyMove = false
                )
            }.sortedByDescending { it.compositeScore }
        }

        val best = evaluatedMoves.first()
        val runnerUp = evaluatedMoves.getOrNull(1)
        val confidence = computeRecommendationConfidence(
            best = best,
            runnerUp = runnerUp,
            mode = modeUsed,
            simulationsRun = totalSimulationsExecuted,
            unknownRatio = gameState.unknownTiles.size / 28f
        )

        return StrategyRecommendation(
            bestMove = best,
            alternatives = evaluatedMoves.drop(1).take(3),
            opponentProfile = opponentProfile,
            mode = modeUsed,
            simulationsRun = totalSimulationsExecuted,
            confidence = confidence,
            computationTimeMs = elapsedMs(startNs),
            gameStateTimestampMs = gameState.timestampMs
        )
    }

    private fun computeRecommendationConfidence(
        best: EvaluatedMove,
        runnerUp: EvaluatedMove?,
        mode: StrategyMode,
        simulationsRun: Int,
        unknownRatio: Float
    ): Float {
        if (mode == StrategyMode.EXACT_MINIMAX) {
            return if (runnerUp != null && abs(best.winProbability - runnerUp.winProbability) < 0.01f) {
                0.92f
            } else {
                0.98f
            }
        }
        val scoreGap = runnerUp?.let { (best.compositeScore - it.compositeScore) / 25.0 } ?: 1.0
        val winGap = runnerUp?.let { abs(best.winProbability - it.winProbability).toDouble() * 1.8 } ?: 0.5
        val sampleFactor = (simulationsRun / 400.0).coerceIn(0.4, 1.0)
        val visibilityBonus = (1.0 - unknownRatio * 0.45).coerceIn(0.55, 1.0)

        val raw = 0.52 + (scoreGap.coerceIn(0.0, 1.0) * 0.24) + (winGap.coerceIn(0.0, 1.0) * 0.14)
        return (raw * (0.85 + 0.15 * sampleFactor) * (0.85 + 0.15 * visibilityBonus))
            .toFloat()
            .coerceIn(0.50f, 0.96f)
    }

    private fun elapsedMs(startNs: Long): Long =
        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
}
