package com.domino.aiassistant.engine

import com.domino.aiassistant.vision.ExtractedVisionState
import kotlin.math.roundToInt

/**
 * Authoritative Double-Six Domino Rules & State Engine.
 * Supports configurable initial tile counts, player counts, and draw rules
 * (DRAW_UNTIL_PLAYABLE, DRAW_ONE, BLOCK_NO_DRAW).
 */
class DominoGameEngine {

    fun generateAllTiles(): List<DominoTile> = ALL_DOUBLE_SIX_TILES

    fun calculateRemainingTiles(knownTiles: Collection<DominoTile>): List<DominoTile> {
        val knownIds = knownTiles.map { it.id }.toSet()
        return ALL_DOUBLE_SIX_TILES.filter { it.id !in knownIds }
    }

    fun updateUnknownTiles(
        playerHand: List<DominoTile>,
        boardTiles: List<DominoTile>
    ): List<DominoTile> {
        val knownIds = HashSet<String>(playerHand.size + boardTiles.size)
        boardTiles.forEach { knownIds.add(it.id) }
        playerHand.forEach { knownIds.add(it.id) }
        return ALL_DOUBLE_SIX_TILES.filter { it.id !in knownIds }
    }

    fun calculateRemainingPoints(tiles: Collection<DominoTile>): Int =
        tiles.sumOf { it.points }

    fun fromVisionState(
        visionState: ExtractedVisionState,
        settings: AssistantSettings,
        previousState: GameState? = null
    ): GameState {
        // Deduplicate by canonical tile ID; board takes precedence if any conflict escaped review.
        val boardUnique = visionState.trustedBoardTiles.distinctBy { it.id }
        val boardIds = boardUnique.map { it.id }.toSet()
        val handUnique = visionState.trustedHandTiles
            .distinctBy { it.id }
            .filter { it.id !in boardIds }

        val leftEnd = if (boardUnique.isEmpty()) null else visionState.leftOpenEnd
        val rightEnd = if (boardUnique.isEmpty()) null else visionState.rightOpenEnd

        val unknown = updateUnknownTiles(handUnique, boardUnique)
        val remainingOffPlayerAndBoard = unknown.size // opponent(s) + market

        val isFreshRound = previousState == null ||
            (boardUnique.size < previousState.boardTiles.size && previousState.boardTiles.size >= 3)

        var opponentCount: Int
        var marketCount: Int
        var drawnByPlayer = if (isFreshRound) 0 else previousState!!.drawnByPlayerCount
        var drawnByOpponent = if (isFreshRound) 0 else previousState!!.drawnByOpponentCount
        var playerPassed = if (isFreshRound) emptySet<Int>() else previousState!!.playerPassedOnNumbers
        var opponentPassed = if (isFreshRound) emptySet<Int>() else previousState!!.opponentPassedOnNumbers
        var consecutivePasses = if (isFreshRound) 0 else previousState!!.consecutivePasses
        var hasDrawnThisTurn = false

        if (isFreshRound) {
            opponentCount = estimateInitialOpponentCount(
                boardCount = boardUnique.size,
                remainingOffPlayerAndBoard = remainingOffPlayerAndBoard,
                settings = settings
            )
            marketCount = (remainingOffPlayerAndBoard - opponentCount).coerceAtLeast(0)
        } else {
            val prev = previousState!!
            val prevBoardIds = prev.boardTiles.map { it.id }.toSet()
            val prevHandIds = prev.playerHand.map { it.id }.toSet()
            val curHandIds = handUnique.map { it.id }.toSet()

            val newlyPlayedFromHand = prevHandIds.count { it !in curHandIds && it in boardIds }
            val newlyAddedToBoard = boardIds.count { it !in prevBoardIds }
            val newlyDrawnByPlayer = curHandIds.count { it !in prevHandIds && it !in prevBoardIds }
            val newlyPlayedByOpponent = (newlyAddedToBoard - newlyPlayedFromHand).coerceAtLeast(0)

            var nextOpp = (prev.opponentTileCount - newlyPlayedByOpponent)
                .coerceIn(0, remainingOffPlayerAndBoard)
            var nextMarket = (remainingOffPlayerAndBoard - nextOpp).coerceAtLeast(0)

            if (newlyDrawnByPlayer > 0) {
                drawnByPlayer += newlyDrawnByPlayer
                if (prev.leftOpenEnd != null && prev.rightOpenEnd != null && newlyPlayedFromHand == 0) {
                    playerPassed = playerPassed + setOf(prev.leftOpenEnd, prev.rightOpenEnd)
                }
                hasDrawnThisTurn = newlyPlayedFromHand == 0
            }

            if (newlyAddedToBoard > 0) {
                consecutivePasses = 0
            }

            // Keep opponent count strictly bounded by available unknown pool
            nextOpp = nextOpp.coerceIn(0, remainingOffPlayerAndBoard)
            nextMarket = (remainingOffPlayerAndBoard - nextOpp).coerceAtLeast(0)

            opponentCount = nextOpp
            marketCount = nextMarket
        }

        val initialState = GameState(
            playerHand = handUnique,
            boardTiles = boardUnique,
            leftOpenEnd = leftEnd,
            rightOpenEnd = rightEnd,
            opponentTileCount = opponentCount,
            marketTileCount = marketCount,
            unknownTiles = unknown,
            currentTurn = MoveActor.PLAYER,
            consecutivePasses = consecutivePasses,
            hasDrawnThisTurn = hasDrawnThisTurn,
            drawRule = settings.drawRule,
            initialTilesPerPlayer = settings.initialTilesPerPlayer,
            playerCount = settings.playerCount,
            playerPassedOnNumbers = playerPassed,
            opponentPassedOnNumbers = opponentPassed,
            drawnByPlayerCount = drawnByPlayer,
            drawnByOpponentCount = drawnByOpponent,
            timestampMs = visionState.timestampMs
        )
        val endOutcome = detectGameEnd(initialState)
        return initialState.copy(
            status = endOutcome.status,
            endReason = endOutcome.reason
        )
    }

    fun updatePlayerHand(state: GameState, newHand: List<DominoTile>): GameState {
        val boardIds = state.boardTiles.map { it.id }.toSet()
        val dedupHand = newHand.distinctBy { it.id }.filter { it.id !in boardIds }
        val unknown = updateUnknownTiles(dedupHand, state.boardTiles)
        val clampedOpp = state.opponentTileCount.coerceIn(0, unknown.size)
        val clampedMarket = (unknown.size - clampedOpp).coerceAtLeast(0)
        val next = state.copy(
            playerHand = dedupHand,
            unknownTiles = unknown,
            opponentTileCount = clampedOpp,
            marketTileCount = clampedMarket,
            timestampMs = System.currentTimeMillis()
        )
        val endOutcome = detectGameEnd(next)
        return next.copy(status = endOutcome.status, endReason = endOutcome.reason)
    }

    fun updateBoard(
        state: GameState,
        newBoardTiles: List<DominoTile>,
        leftOpenEnd: Int?,
        rightOpenEnd: Int?
    ): GameState {
        val dedupBoard = newBoardTiles.distinctBy { it.id }
        val boardIds = dedupBoard.map { it.id }.toSet()
        val dedupHand = state.playerHand.filter { it.id !in boardIds }
        val unknown = updateUnknownTiles(dedupHand, dedupBoard)
        val clampedOpp = state.opponentTileCount.coerceIn(0, unknown.size)
        val clampedMarket = (unknown.size - clampedOpp).coerceAtLeast(0)
        val next = state.copy(
            playerHand = dedupHand,
            boardTiles = dedupBoard,
            leftOpenEnd = if (dedupBoard.isEmpty()) null else leftOpenEnd,
            rightOpenEnd = if (dedupBoard.isEmpty()) null else rightOpenEnd,
            unknownTiles = unknown,
            opponentTileCount = clampedOpp,
            marketTileCount = clampedMarket,
            timestampMs = System.currentTimeMillis()
        )
        val endOutcome = detectGameEnd(next)
        return next.copy(status = endOutcome.status, endReason = endOutcome.reason)
    }

    fun updateOpponentTileCount(state: GameState, count: Int): GameState {
        val maxPossible = state.unknownTiles.size
        val clampedOpp = count.coerceIn(0, maxPossible)
        val nextMarket = (maxPossible - clampedOpp).coerceAtLeast(0)
        val next = state.copy(
            opponentTileCount = clampedOpp,
            marketTileCount = nextMarket,
            timestampMs = System.currentTimeMillis()
        )
        val endOutcome = detectGameEnd(next)
        return next.copy(status = endOutcome.status, endReason = endOutcome.reason)
    }

    /**
     * Returns legal strategic moves for the specified hand (defaults to player's hand).
     * When leftOpenEnd == rightOpenEnd and includeSymmetricEnds == false, deduplicates identical
     * open-end outcomes by preferring PlaySide.LEFT.
     */
    fun getPlayableMoves(
        state: GameState,
        hand: List<DominoTile> = state.playerHand,
        includeSymmetricEnds: Boolean = false
    ): List<DominoMove> {
        if (state.status != SessionStatus.ACTIVE) return emptyList()

        val leftEnd = state.leftOpenEnd
        val rightEnd = state.rightOpenEnd

        // Empty board: any tile may open at CENTER.
        if (leftEnd == null && rightEnd == null) {
            return hand.map { tile ->
                DominoMove(
                    tile = tile,
                    side = PlaySide.CENTER,
                    matchedEnd = null,
                    resultingLeftOpenEnd = tile.left,
                    resultingRightOpenEnd = tile.right
                )
            }
        }

        val tileMoves = mutableListOf<DominoMove>()
        val bothEndsEqual = leftEnd != null && rightEnd != null && leftEnd == rightEnd

        for (tile in hand) {
            if (leftEnd != null && matchesPip(tile, leftEnd)) {
                tileMoves += DominoMove(
                    tile = tile,
                    side = PlaySide.LEFT,
                    matchedEnd = leftEnd,
                    resultingLeftOpenEnd = otherEnd(tile, leftEnd),
                    resultingRightOpenEnd = rightEnd
                )
            }
            if (rightEnd != null && matchesPip(tile, rightEnd)) {
                if (!bothEndsEqual || includeSymmetricEnds) {
                    tileMoves += DominoMove(
                        tile = tile,
                        side = PlaySide.RIGHT,
                        matchedEnd = rightEnd,
                        resultingLeftOpenEnd = leftEnd,
                        resultingRightOpenEnd = otherEnd(tile, rightEnd)
                    )
                }
            }
        }

        if (tileMoves.isNotEmpty()) {
            return tileMoves
        }

        // No matching tile in hand -> evaluate Draw / Pass rules.
        val canDraw = canActorDraw(state)
        return if (canDraw) {
            listOf(
                DominoMove(
                    tile = null,
                    side = PlaySide.DRAW,
                    matchedEnd = null,
                    resultingLeftOpenEnd = leftEnd,
                    resultingRightOpenEnd = rightEnd
                )
            )
        } else {
            listOf(
                DominoMove(
                    tile = null,
                    side = PlaySide.PASS,
                    matchedEnd = null,
                    resultingLeftOpenEnd = leftEnd,
                    resultingRightOpenEnd = rightEnd
                )
            )
        }
    }

    fun canActorDraw(state: GameState): Boolean {
        if (state.marketTileCount <= 0) return false
        return when (state.drawRule) {
            DrawRule.DRAW_UNTIL_PLAYABLE -> true
            DrawRule.DRAW_ONE -> !state.hasDrawnThisTurn
            DrawRule.BLOCK_NO_DRAW -> false
        }
    }

    fun validateMove(
        state: GameState,
        move: DominoMove,
        actor: MoveActor = MoveActor.PLAYER
    ): MoveValidationResult {
        if (state.status != SessionStatus.ACTIVE) {
            return MoveValidationResult(false, "Round has already ended (${state.status}).")
        }

        val actorHand = if (actor == MoveActor.PLAYER) state.playerHand else null

        return when (move.side) {
            PlaySide.DRAW -> {
                if (actor == MoveActor.PLAYER && hasAnyTilePlacement(state, state.playerHand)) {
                    return MoveValidationResult(false, "Cannot draw when a playable tile is already in hand.")
                }
                if (!canActorDraw(state)) {
                    return MoveValidationResult(false, "Draw is not allowed by rule (${state.drawRule}) or empty market.")
                }
                MoveValidationResult(true)
            }

            PlaySide.PASS -> {
                if (actor == MoveActor.PLAYER && hasAnyTilePlacement(state, state.playerHand)) {
                    return MoveValidationResult(false, "Cannot pass while holding a playable tile.")
                }
                if (canActorDraw(state)) {
                    return MoveValidationResult(false, "Must draw from market before passing under ${state.drawRule}.")
                }
                MoveValidationResult(true)
            }

            PlaySide.CENTER -> {
                val tile = move.tile
                    ?: return MoveValidationResult(false, "Tile is required for CENTER play.")
                if (!state.isBoardEmpty) {
                    return MoveValidationResult(false, "CENTER play is only valid on an empty board.")
                }
                if (actorHand != null && actorHand.none { it.id == tile.id }) {
                    return MoveValidationResult(false, "Tile ${tile.id} is not in player's hand.")
                }
                if (state.boardTiles.any { it.id == tile.id }) {
                    return MoveValidationResult(false, "Tile ${tile.id} is already on the board.")
                }
                MoveValidationResult(true)
            }

            PlaySide.LEFT -> {
                val tile = move.tile
                    ?: return MoveValidationResult(false, "Tile is required for LEFT play.")
                val leftEnd = state.leftOpenEnd
                    ?: return MoveValidationResult(false, "Board has no left open end; use CENTER first.")
                if (actorHand != null && actorHand.none { it.id == tile.id }) {
                    return MoveValidationResult(false, "Tile ${tile.id} is not in player's hand.")
                }
                if (state.boardTiles.any { it.id == tile.id }) {
                    return MoveValidationResult(false, "Tile ${tile.id} is already on the board.")
                }
                if (!matchesPip(tile, leftEnd)) {
                    return MoveValidationResult(false, "Tile ${tile.id} does not match left open end ($leftEnd).")
                }
                MoveValidationResult(true)
            }

            PlaySide.RIGHT -> {
                val tile = move.tile
                    ?: return MoveValidationResult(false, "Tile is required for RIGHT play.")
                val rightEnd = state.rightOpenEnd
                    ?: return MoveValidationResult(false, "Board has no right open end; use CENTER first.")
                if (actorHand != null && actorHand.none { it.id == tile.id }) {
                    return MoveValidationResult(false, "Tile ${tile.id} is not in player's hand.")
                }
                if (state.boardTiles.any { it.id == tile.id }) {
                    return MoveValidationResult(false, "Tile ${tile.id} is already on the board.")
                }
                if (!matchesPip(tile, rightEnd)) {
                    return MoveValidationResult(false, "Tile ${tile.id} does not match right open end ($rightEnd).")
                }
                MoveValidationResult(true)
            }
        }
    }

    /**
     * Applies a validated move to [state] and returns the resulting [GameState],
     * automatically recalculating open ends, unknown tiles, draw inferences, and end detection.
     */
    fun applyMove(
        state: GameState,
        move: DominoMove,
        actor: MoveActor = MoveActor.PLAYER,
        drawnTile: DominoTile? = null
    ): GameState {
        val validation = validateMove(state, move, actor)
        require(validation.isValid) { validation.reason ?: "Invalid domino move" }

        val openEndsSnapshot = setOfNotNull(state.leftOpenEnd, state.rightOpenEnd)
        val nextActor = if (actor == MoveActor.PLAYER) MoveActor.OPPONENT else MoveActor.PLAYER

        val updated = when (move.side) {
            PlaySide.DRAW -> {
                val nextMarket = (state.marketTileCount - 1).coerceAtLeast(0)
                if (actor == MoveActor.PLAYER) {
                    val nextHand = if (drawnTile != null && state.boardTiles.none { it.id == drawnTile.id } &&
                        state.playerHand.none { it.id == drawnTile.id }
                    ) {
                        state.playerHand + drawnTile
                    } else {
                        state.playerHand
                    }
                    val nextUnknown = updateUnknownTiles(nextHand, state.boardTiles)
                    state.copy(
                        playerHand = nextHand,
                        marketTileCount = nextMarket,
                        unknownTiles = nextUnknown,
                        hasDrawnThisTurn = true,
                        playerPassedOnNumbers = state.playerPassedOnNumbers + openEndsSnapshot,
                        drawnByPlayerCount = state.drawnByPlayerCount + 1,
                        lastMoveSummary = "Player drew from market${drawnTile?.let { " (${it.id})" } ?: ""}",
                        timestampMs = System.currentTimeMillis()
                    )
                } else {
                    state.copy(
                        opponentTileCount = state.opponentTileCount + 1,
                        marketTileCount = nextMarket,
                        hasDrawnThisTurn = true,
                        opponentPassedOnNumbers = state.opponentPassedOnNumbers + openEndsSnapshot,
                        drawnByOpponentCount = state.drawnByOpponentCount + 1,
                        lastMoveSummary = "Opponent drew from market",
                        timestampMs = System.currentTimeMillis()
                    )
                }
            }

            PlaySide.PASS -> {
                val nextPasses = state.consecutivePasses + 1
                if (actor == MoveActor.PLAYER) {
                    state.copy(
                        currentTurn = nextActor,
                        consecutivePasses = nextPasses,
                        hasDrawnThisTurn = false,
                        playerPassedOnNumbers = state.playerPassedOnNumbers + openEndsSnapshot,
                        lastMoveSummary = "Player passed",
                        timestampMs = System.currentTimeMillis()
                    )
                } else {
                    state.copy(
                        currentTurn = nextActor,
                        consecutivePasses = nextPasses,
                        hasDrawnThisTurn = false,
                        opponentPassedOnNumbers = state.opponentPassedOnNumbers + openEndsSnapshot,
                        lastMoveSummary = "Opponent passed",
                        timestampMs = System.currentTimeMillis()
                    )
                }
            }

            PlaySide.CENTER -> {
                val tile = move.tile!!
                val newChain = listOf(PlacedBoardTile(tile, tile.left, tile.right))
                val newBoard = listOf(tile)
                applyTilePlacementUpdate(
                    state = state,
                    actor = actor,
                    playedTile = tile,
                    newBoard = newBoard,
                    newChain = newChain,
                    newLeftEnd = tile.left,
                    newRightEnd = tile.right,
                    nextActor = nextActor,
                    summary = "${actor.name} opened with ${tile.id}"
                )
            }

            PlaySide.LEFT -> {
                val tile = move.tile!!
                val leftEnd = state.leftOpenEnd!!
                val newLeft = otherEnd(tile, leftEnd)
                val placed = PlacedBoardTile(tile, newLeft, leftEnd)
                val newChain = listOf(placed) + state.placedChain
                val newBoard = listOf(tile) + state.boardTiles
                applyTilePlacementUpdate(
                    state = state,
                    actor = actor,
                    playedTile = tile,
                    newBoard = newBoard,
                    newChain = newChain,
                    newLeftEnd = newLeft,
                    newRightEnd = state.rightOpenEnd,
                    nextActor = nextActor,
                    summary = "${actor.name} played ${tile.id} LEFT"
                )
            }

            PlaySide.RIGHT -> {
                val tile = move.tile!!
                val rightEnd = state.rightOpenEnd!!
                val newRight = otherEnd(tile, rightEnd)
                val placed = PlacedBoardTile(tile, rightEnd, newRight)
                val newChain = state.placedChain + placed
                val newBoard = state.boardTiles + tile
                applyTilePlacementUpdate(
                    state = state,
                    actor = actor,
                    playedTile = tile,
                    newBoard = newBoard,
                    newChain = newChain,
                    newLeftEnd = state.leftOpenEnd,
                    newRightEnd = newRight,
                    nextActor = nextActor,
                    summary = "${actor.name} played ${tile.id} RIGHT"
                )
            }
        }

        val endOutcome = detectGameEnd(updated)
        return updated.copy(
            status = endOutcome.status,
            endReason = endOutcome.reason
        )
    }

    private fun applyTilePlacementUpdate(
        state: GameState,
        actor: MoveActor,
        playedTile: DominoTile,
        newBoard: List<DominoTile>,
        newChain: List<PlacedBoardTile>,
        newLeftEnd: Int?,
        newRightEnd: Int?,
        nextActor: MoveActor,
        summary: String
    ): GameState {
        val nextHand = if (actor == MoveActor.PLAYER) {
            state.playerHand.filterNot { it.id == playedTile.id }
        } else {
            state.playerHand
        }
        val nextOpponentCount = if (actor == MoveActor.OPPONENT) {
            (state.opponentTileCount - 1).coerceAtLeast(0)
        } else {
            state.opponentTileCount
        }
        val nextUnknown = updateUnknownTiles(nextHand, newBoard)
        val nextMarket = (nextUnknown.size - nextOpponentCount).coerceAtLeast(0)

        return state.copy(
            playerHand = nextHand,
            boardTiles = newBoard,
            placedChain = newChain,
            leftOpenEnd = newLeftEnd,
            rightOpenEnd = newRightEnd,
            opponentTileCount = nextOpponentCount,
            marketTileCount = nextMarket,
            unknownTiles = nextUnknown,
            currentTurn = nextActor,
            consecutivePasses = 0,
            hasDrawnThisTurn = false,
            lastMoveSummary = summary,
            timestampMs = System.currentTimeMillis()
        )
    }

    fun detectGameEnd(state: GameState): GameEndOutcome {
        val playerPts = calculateRemainingPoints(state.playerHand)

        if (state.boardTiles.isNotEmpty() && state.playerHand.isEmpty()) {
            return GameEndOutcome(
                status = SessionStatus.WON,
                reason = GameEndReason.PLAYER_EMPTY_HAND,
                playerPoints = 0,
                opponentPoints = estimateOpponentPoints(state)
            )
        }

        if (state.boardTiles.isNotEmpty() && state.opponentTileCount <= 0) {
            return GameEndOutcome(
                status = SessionStatus.LOST,
                reason = GameEndReason.OPPONENT_EMPTY_HAND,
                playerPoints = playerPts,
                opponentPoints = 0
            )
        }

        val noMarketDrawAvailable = state.marketTileCount == 0 || state.drawRule == DrawRule.BLOCK_NO_DRAW
        val consecutiveBlock = state.consecutivePasses >= state.playerCount && noMarketDrawAvailable

        val left = state.leftOpenEnd
        val right = state.rightOpenEnd
        val deadlockedBoard = state.boardTiles.isNotEmpty() &&
            noMarketDrawAvailable &&
            left != null && right != null &&
            !hasAnyTilePlacement(state, state.playerHand) &&
            state.unknownTiles.none { matchesPip(it, left) || matchesPip(it, right) }

        if (consecutiveBlock || deadlockedBoard) {
            val estOppPts = estimateOpponentPoints(state)
            return when {
                estOppPts == null -> GameEndOutcome(
                    status = SessionStatus.ACTIVE,
                    reason = GameEndReason.NONE,
                    playerPoints = playerPts,
                    opponentPoints = null
                )
                playerPts < estOppPts -> GameEndOutcome(
                    status = SessionStatus.WON,
                    reason = GameEndReason.BLOCKED_PLAYER_WIN,
                    playerPoints = playerPts,
                    opponentPoints = estOppPts
                )
                playerPts > estOppPts -> GameEndOutcome(
                    status = SessionStatus.LOST,
                    reason = GameEndReason.BLOCKED_OPPONENT_WIN,
                    playerPoints = playerPts,
                    opponentPoints = estOppPts
                )
                else -> GameEndOutcome(
                    status = SessionStatus.DRAW,
                    reason = GameEndReason.BLOCKED_TIE,
                    playerPoints = playerPts,
                    opponentPoints = estOppPts
                )
            }
        }

        return GameEndOutcome(
            status = SessionStatus.ACTIVE,
            reason = GameEndReason.NONE,
            playerPoints = playerPts,
            opponentPoints = null
        )
    }

    fun hasAnyTilePlacement(state: GameState, hand: List<DominoTile>): Boolean {
        if (hand.isEmpty()) return false
        val left = state.leftOpenEnd
        val right = state.rightOpenEnd
        if (left == null && right == null) return true
        return hand.any { tile ->
            (left != null && matchesPip(tile, left)) ||
                (right != null && matchesPip(tile, right))
        }
    }

    private fun estimateOpponentPoints(state: GameState): Int? {
        if (state.opponentTileCount <= 0) return 0
        if (state.unknownTiles.isEmpty()) return 0
        if (state.unknownTiles.size <= state.opponentTileCount) {
            return calculateRemainingPoints(state.unknownTiles)
        }
        val avgTilePts = state.unknownTiles.sumOf { it.points }.toDouble() / state.unknownTiles.size
        return (avgTilePts * state.opponentTileCount).roundToInt()
    }

    private fun estimateInitialOpponentCount(
        boardCount: Int,
        remainingOffPlayerAndBoard: Int,
        settings: AssistantSettings
    ): Int {
        if (remainingOffPlayerAndBoard <= 0) return 0
        val players = settings.playerCount.coerceAtLeast(2)
        val initial = settings.initialTilesPerPlayer.coerceIn(1, 14)

        if (boardCount == 0) {
            return initial.coerceAtMost(remainingOffPlayerAndBoard)
        }

        // Standard estimation before turn-by-turn history exists:
        // If total off-player/board tiles <= initial hand limit, most belong to opponent(s).
        val approxOppPlays = boardCount / players
        val naiveRemaining = (initial - approxOppPlays).coerceAtLeast(1)
        return naiveRemaining.coerceAtMost(remainingOffPlayerAndBoard)
    }

    companion object {
        val ALL_DOUBLE_SIX_TILES: List<DominoTile> = buildList(28) {
            for (left in 0..6) {
                for (right in left..6) {
                    add(DominoTile(left, right))
                }
            }
        }

        fun matchesPip(tile: DominoTile, pip: Int): Boolean =
            tile.left == pip || tile.right == pip

        fun otherEnd(tile: DominoTile, matchedPip: Int): Int {
            require(matchesPip(tile, matchedPip)) {
                "Tile ${tile.id} does not match pip $matchedPip"
            }
            return if (tile.left == matchedPip) tile.right else tile.left
        }
    }
}
