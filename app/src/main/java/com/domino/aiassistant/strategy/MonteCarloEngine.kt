package com.domino.aiassistant.strategy

import com.domino.aiassistant.engine.DominoMove
import com.domino.aiassistant.engine.DominoTile
import com.domino.aiassistant.engine.DrawRule
import com.domino.aiassistant.engine.GameState
import com.domino.aiassistant.engine.PlaySide
import kotlin.random.Random

data class MonteCarloMoveResult(
    val move: DominoMove,
    val winProbability: Float,
    val expectedScoreDiff: Double,
    val simulationsExecuted: Int
)

/**
 * Perfect-Information Monte Carlo (PIMC) rollout engine.
 * Samples consistent hidden worlds (opponent hand + market pile) and simulates full Double-Six
 * rounds under the configured DrawRule within a strict latency budget.
 */
class MonteCarloEngine(
    private val opponentAnalysis: OpponentAnalysis = OpponentAnalysis(),
    private val maxBudgetMs: Long = 420L
) {

    fun simulateMoves(
        state: GameState,
        candidateMoves: List<DominoMove>,
        totalSimulations: Int,
        seed: Long? = null
    ): Map<DominoMove, MonteCarloMoveResult> {
        if (candidateMoves.isEmpty()) return emptyMap()

        val random = if (seed != null) Random(seed) else Random.Default
        val perMoveTarget = (totalSimulations / candidateMoves.size).coerceIn(20, 600)
        val deadlineNs = System.nanoTime() + maxBudgetMs * 1_000_000L

        val wins = DoubleArray(candidateMoves.size)
        val scoreDiffSums = DoubleArray(candidateMoves.size)
        val counts = IntArray(candidateMoves.size)

        // Interleave rounds across candidates so even if time budget triggers early,
        // every candidate receives balanced sample counts!
        for (round in 0 until perMoveTarget) {
            if (round >= 12 && System.nanoTime() >= deadlineNs) break

            // Common random numbers (CRN) variance reduction: test every candidate move
            // against the same sampled hidden world on each round.
            val (sampledOppHand, sampledMarket) = opponentAnalysis.sampleOpponentAndMarket(state, random)

            for (idx in candidateMoves.indices) {
                val move = candidateMoves[idx]
                val outcome = playSingleRollout(
                    initialState = state,
                    openingPlayerMove = move,
                    sampledOpponentHand = sampledOppHand,
                    sampledMarket = sampledMarket,
                    random = random
                )
                wins[idx] += outcome.winCredit
                scoreDiffSums[idx] += outcome.scoreDiff
                counts[idx]++
            }
        }

        return candidateMoves.indices.associate { idx ->
            val count = counts[idx].coerceAtLeast(1)
            val move = candidateMoves[idx]
            move to MonteCarloMoveResult(
                move = move,
                winProbability = (wins[idx] / count).toFloat().coerceIn(0f, 1f),
                expectedScoreDiff = scoreDiffSums[idx] / count,
                simulationsExecuted = counts[idx]
            )
        }
    }

    private data class RolloutOutcome(
        val winCredit: Double,
        val scoreDiff: Double
    )

    private fun playSingleRollout(
        initialState: GameState,
        openingPlayerMove: DominoMove,
        sampledOpponentHand: List<DominoTile>,
        sampledMarket: List<DominoTile>,
        random: Random
    ): RolloutOutcome {
        val playerHand = initialState.playerHand.toMutableList()
        val oppHand = sampledOpponentHand.toMutableList()
        val market = sampledMarket.toMutableList()

        var leftEnd = initialState.leftOpenEnd
        var rightEnd = initialState.rightOpenEnd
        var consecutivePasses = initialState.consecutivePasses
        var isPlayerTurn: Boolean

        val playerAvoidPips = initialState.opponentPassedOnNumbers.toMutableSet()
        val oppAvoidPips = initialState.playerPassedOnNumbers.toMutableSet()

        // Apply candidate move
        if (openingPlayerMove.isPlayTile) {
            val tile = openingPlayerMove.tile!!
            playerHand.removeAll { it.id == tile.id }
            leftEnd = openingPlayerMove.resultingLeftOpenEnd
            rightEnd = openingPlayerMove.resultingRightOpenEnd
            consecutivePasses = 0
            if (playerHand.isEmpty()) {
                val oppPts = oppHand.sumOf { it.points }
                return RolloutOutcome(1.0, oppPts.toDouble())
            }
            isPlayerTurn = false
        } else if (openingPlayerMove.side == PlaySide.DRAW) {
            if (market.isNotEmpty()) {
                playerHand += market.removeAt(market.lastIndex)
            }
            isPlayerTurn = true
        } else {
            consecutivePasses++
            isPlayerTurn = false
        }

        var ply = 0
        while (ply < 64) {
            ply++
            if (playerHand.isEmpty()) {
                return RolloutOutcome(1.0, oppHand.sumOf { it.points }.toDouble())
            }
            if (oppHand.isEmpty()) {
                return RolloutOutcome(0.0, -playerHand.sumOf { it.points }.toDouble())
            }
            if (consecutivePasses >= initialState.playerCount.coerceAtLeast(2) &&
                (market.isEmpty() || initialState.drawRule == DrawRule.BLOCK_NO_DRAW)
            ) {
                return resolveBlockedOutcome(playerHand, oppHand)
            }

            val activeHand = if (isPlayerTurn) playerHand else oppHand
            val avoidPips = if (isPlayerTurn) playerAvoidPips else oppAvoidPips

            var chosen = opponentAnalysis.selectTacticalRolloutMove(
                hand = activeHand,
                leftEnd = leftEnd,
                rightEnd = rightEnd,
                avoidPips = avoidPips,
                random = random
            )

            if (chosen == null) {
                // Record observed weakness on open ends
                if (leftEnd != null) {
                    if (isPlayerTurn) oppAvoidPips.add(leftEnd) else playerAvoidPips.add(leftEnd)
                }
                if (rightEnd != null) {
                    if (isPlayerTurn) oppAvoidPips.add(rightEnd) else playerAvoidPips.add(rightEnd)
                }

                when (initialState.drawRule) {
                    DrawRule.BLOCK_NO_DRAW -> {
                        consecutivePasses++
                    }

                    DrawRule.DRAW_ONE -> {
                        if (market.isNotEmpty()) {
                            activeHand += market.removeAt(market.lastIndex)
                            chosen = opponentAnalysis.selectTacticalRolloutMove(
                                hand = activeHand,
                                leftEnd = leftEnd,
                                rightEnd = rightEnd,
                                avoidPips = avoidPips,
                                random = random
                            )
                        }
                        if (chosen == null) {
                            consecutivePasses++
                        }
                    }

                    DrawRule.DRAW_UNTIL_PLAYABLE -> {
                        while (chosen == null && market.isNotEmpty()) {
                            activeHand += market.removeAt(market.lastIndex)
                            chosen = opponentAnalysis.selectTacticalRolloutMove(
                                hand = activeHand,
                                leftEnd = leftEnd,
                                rightEnd = rightEnd,
                                avoidPips = avoidPips,
                                random = random
                            )
                        }
                        if (chosen == null) {
                            consecutivePasses++
                        }
                    }
                }
            }

            if (chosen != null) {
                val played = chosen.tile!!
                activeHand.removeAll { it.id == played.id }
                leftEnd = chosen.resultingLeftOpenEnd
                rightEnd = chosen.resultingRightOpenEnd
                consecutivePasses = 0
            }

            isPlayerTurn = !isPlayerTurn
        }

        return resolveBlockedOutcome(playerHand, oppHand)
    }

    private fun resolveBlockedOutcome(
        playerHand: List<DominoTile>,
        oppHand: List<DominoTile>
    ): RolloutOutcome {
        val pPts = playerHand.sumOf { it.points }
        val oPts = oppHand.sumOf { it.points }
        return when {
            pPts < oPts -> RolloutOutcome(1.0, (oPts - pPts).toDouble())
            pPts > oPts -> RolloutOutcome(0.0, (oPts - pPts).toDouble())
            else -> RolloutOutcome(0.5, 0.0)
        }
    }
}
