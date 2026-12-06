package com.domino.aiassistant.data.repository

import com.domino.aiassistant.data.database.AnalysisResultEntity
import com.domino.aiassistant.data.database.DetectedTileEntity
import com.domino.aiassistant.data.database.GameSessionEntity
import com.domino.aiassistant.data.database.MoveHistoryEntity
import com.domino.aiassistant.engine.AssistantSettings
import com.domino.aiassistant.engine.GameState
import com.domino.aiassistant.engine.MoveActor
import com.domino.aiassistant.engine.PlaySide
import com.domino.aiassistant.engine.SessionStatus
import com.domino.aiassistant.strategy.StrategyExplanationFormatter
import com.domino.aiassistant.strategy.StrategyRecommendation
import com.domino.aiassistant.vision.ExtractedVisionState
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

/**
 * Automatically records round sessions, detected tiles, strategic analyses, and inferred
 * player/opponent moves into Room without blocking the live ScreenCaptureService loop.
 */
class GameSessionRecorder(
    private val repository: DominoRepository
) {
    private val mutex = Mutex()

    private var activeSessionId: Long? = null
    private var activeSessionEntity: GameSessionEntity? = null
    private var lastGameState: GameState? = null
    private var lastRecommendation: StrategyRecommendation? = null
    private var moveIndexCounter: Int = 0
    private var lastSnapshotSignature: String? = null

    suspend fun recordSnapshot(
        visionState: ExtractedVisionState,
        gameState: GameState,
        recommendation: StrategyRecommendation?,
        settings: AssistantSettings,
        notes: String = "WePlay Round"
    ): Long? = mutex.withLock {
        if (!visionState.isGameScreen) return null

        val prev = lastGameState
        val isNewRound = activeSessionId == null ||
            (prev != null && gameState.boardTiles.size < prev.boardTiles.size && prev.boardTiles.size >= 3)

        if (isNewRound) {
            finalizePreviousIfActive()
            val newEntity = GameSessionEntity(
                playerCount = settings.playerCount,
                initialTileCount = settings.initialTilesPerPlayer,
                drawRule = settings.drawRule.name,
                status = gameState.status.name,
                notes = notes
            )
            val newId = repository.createSession(newEntity)
            activeSessionId = newId
            activeSessionEntity = newEntity.copy(id = newId)
            moveIndexCounter = 0
            lastGameState = null
            lastRecommendation = null
            lastSnapshotSignature = null
        }

        val sessionId = activeSessionId ?: return null

        // Record newly detected move transitions against the previous turn state
        val previousState = lastGameState
        if (previousState != null) {
            recordInferredMoves(
                sessionId = sessionId,
                previous = previousState,
                current = gameState,
                previousRecommendation = lastRecommendation,
                settings = settings
            )
        }

        val best = recommendation?.bestMove
        val signature = buildString {
            append(gameState.leftOpenEnd).append('|').append(gameState.rightOpenEnd).append('|')
            append(gameState.playerHand.joinToString(",") { it.id }).append('|')
            append(gameState.boardTiles.size).append('|')
            append(gameState.opponentTileCount).append('|')
            append(best?.move?.tile?.id ?: best?.move?.side?.name ?: "none").append('|')
            append(gameState.status.name)
        }

        if (signature != lastSnapshotSignature) {
            lastSnapshotSignature = signature

            val tileEntities = (visionState.handTiles + visionState.boardTiles).map { det ->
                DetectedTileEntity(
                    sessionId = sessionId,
                    leftPip = det.tile.left,
                    rightPip = det.tile.right,
                    zone = det.zone.name,
                    confidence = det.confidence,
                    isManuallyCorrected = det.isManuallyCorrected
                )
            }
            if (tileEntities.isNotEmpty()) {
                repository.saveDetectedTiles(tileEntities)
            }

            val totalMs = visionState.processingTimeMs + (recommendation?.computationTimeMs ?: 0L)
            val summary = if (best != null) {
                val tileLabel = best.move.tile?.id ?: best.move.side.name
                val winPct = (best.winProbability * 100f).roundToInt()
                "Best: $tileLabel (${best.move.side.name}) • Win $winPct% • [${gameState.leftOpenEnd ?: "-"}|${gameState.rightOpenEnd ?: "-"}]"
            } else {
                "Ends [${gameState.leftOpenEnd ?: "-"}|${gameState.rightOpenEnd ?: "-"}], hand=${gameState.playerHand.size}, opp=${gameState.opponentTileCount}"
            }

            repository.saveAnalysisResult(
                AnalysisResultEntity(
                    sessionId = sessionId,
                    leftOpenEnd = gameState.leftOpenEnd,
                    rightOpenEnd = gameState.rightOpenEnd,
                    playerTileCount = gameState.playerHand.size,
                    opponentTileCount = gameState.opponentTileCount,
                    marketTileCount = gameState.marketTileCount,
                    bestMoveTileId = best?.move?.tile?.id ?: best?.move?.side?.name,
                    bestMoveSide = best?.move?.side?.name,
                    winProbability = best?.winProbability,
                    simulationCount = settings.simulationCount,
                    processingTimeMs = totalMs,
                    summaryText = summary
                )
            )
        }

        if (gameState.status != SessionStatus.ACTIVE) {
            activeSessionEntity?.let { entity ->
                val updated = entity.copy(
                    status = gameState.status.name,
                    endedAt = System.currentTimeMillis(),
                    playerScore = gameState.playerPoints,
                    opponentScore = recommendation?.opponentProfile?.estimatedOpponentTotalPoints?.roundToInt() ?: 0
                )
                repository.updateSession(updated)
                activeSessionEntity = updated
            }
        }

        lastGameState = gameState
        lastRecommendation = recommendation
        return sessionId
    }

    private suspend fun recordInferredMoves(
        sessionId: Long,
        previous: GameState,
        current: GameState,
        previousRecommendation: StrategyRecommendation?,
        settings: AssistantSettings
    ) {
        val prevHandIds = previous.playerHand.map { it.id }.toSet()
        val curHandIds = current.playerHand.map { it.id }.toSet()
        val prevBoardIds = previous.boardTiles.map { it.id }.toSet()
        val curBoardIds = current.boardTiles.map { it.id }.toSet()

        val playerPlayed = previous.playerHand.filter { it.id !in curHandIds && it.id in curBoardIds }
        val opponentPlayed = current.boardTiles.filter { it.id !in prevBoardIds && it.id !in prevHandIds }

        val prevBest = previousRecommendation?.bestMove
        val recTileId = prevBest?.move?.tile?.id
        val recSide = prevBest?.move?.side?.name
        val recReason = prevBest?.let {
            StrategyExplanationFormatter.formatReasons(it.reasons, settings.language)
        } ?: ""

        for (tile in playerPlayed) {
            val inferredSide = inferSidePlayed(previous, current, tile)
            val followed = recTileId != null && recTileId == tile.id &&
                (recSide == null || inferredSide == recSide || inferredSide == "BOARD")
            moveIndexCounter++
            repository.recordMove(
                MoveHistoryEntity(
                    sessionId = sessionId,
                    moveIndex = moveIndexCounter,
                    actor = MoveActor.PLAYER.name,
                    tileId = tile.id,
                    playedSide = inferredSide,
                    recommendedTileId = recTileId,
                    recommendedSide = recSide,
                    evaluationScore = prevBest?.compositeScore,
                    confidence = previousRecommendation?.confidence ?: 1f,
                    reasonSummary = recReason,
                    wasRecommendationFollowed = followed
                )
            )
        }

        for (tile in opponentPlayed) {
            moveIndexCounter++
            repository.recordMove(
                MoveHistoryEntity(
                    sessionId = sessionId,
                    moveIndex = moveIndexCounter,
                    actor = MoveActor.OPPONENT.name,
                    tileId = tile.id,
                    playedSide = "BOARD",
                    wasRecommendationFollowed = false
                )
            )
        }
    }

    private fun inferSidePlayed(
        previous: GameState,
        current: GameState,
        tile: com.domino.aiassistant.engine.DominoTile
    ): String {
        val prevL = previous.leftOpenEnd
        val prevR = previous.rightOpenEnd
        val curL = current.leftOpenEnd
        val curR = current.rightOpenEnd
        if (prevL == null && prevR == null) return PlaySide.CENTER.name
        val matchesLeft = prevL != null && (tile.left == prevL || tile.right == prevL)
        val matchesRight = prevR != null && (tile.left == prevR || tile.right == prevR)
        return when {
            matchesLeft && !matchesRight -> PlaySide.LEFT.name
            matchesRight && !matchesLeft -> PlaySide.RIGHT.name
            curL != prevL && curR == prevR -> PlaySide.LEFT.name
            curR != prevR && curL == prevL -> PlaySide.RIGHT.name
            else -> "BOARD"
        }
    }

    private suspend fun finalizePreviousIfActive() {
        val prev = activeSessionEntity ?: return
        if (prev.status == SessionStatus.ACTIVE.name) {
            repository.updateSession(
                prev.copy(
                    status = SessionStatus.ABORTED.name,
                    endedAt = System.currentTimeMillis()
                )
            )
        }
        activeSessionEntity = null
        activeSessionId = null
    }

    fun reset() {
        activeSessionId = null
        activeSessionEntity = null
        lastGameState = null
        lastRecommendation = null
        moveIndexCounter = 0
        lastSnapshotSignature = null
    }
}
