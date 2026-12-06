package com.domino.aiassistant.engine

enum class GameEndReason {
    NONE,
    PLAYER_EMPTY_HAND,
    OPPONENT_EMPTY_HAND,
    BLOCKED_PLAYER_WIN,
    BLOCKED_OPPONENT_WIN,
    BLOCKED_TIE
}

data class PlacedBoardTile(
    val tile: DominoTile,
    val leftFacingPip: Int,
    val rightFacingPip: Int
)

data class DominoMove(
    val tile: DominoTile? = null,
    val side: PlaySide,
    val matchedEnd: Int? = null,
    val resultingLeftOpenEnd: Int? = null,
    val resultingRightOpenEnd: Int? = null
) {
    val isPlayTile: Boolean
        get() = tile != null && (side == PlaySide.LEFT || side == PlaySide.RIGHT || side == PlaySide.CENTER)
}

data class MoveValidationResult(
    val isValid: Boolean,
    val reason: String? = null
)

data class GameEndOutcome(
    val status: SessionStatus,
    val reason: GameEndReason,
    val playerPoints: Int,
    val opponentPoints: Int?
)

/**
 * Full authoritative state of a Double-Six Domino round maintained by DominoGameEngine.
 * Conservation invariant: playerHand.size + boardTiles.size + unknownTiles.size == 28
 * and opponentTileCount + marketTileCount == unknownTiles.size (for 2-player tracking).
 */
data class GameState(
    val playerHand: List<DominoTile> = emptyList(),
    val boardTiles: List<DominoTile> = emptyList(),
    val placedChain: List<PlacedBoardTile> = emptyList(),
    val leftOpenEnd: Int? = null,
    val rightOpenEnd: Int? = null,
    val opponentTileCount: Int = 7,
    val marketTileCount: Int = 14,
    val unknownTiles: List<DominoTile> = emptyList(),
    val currentTurn: MoveActor = MoveActor.PLAYER,
    val consecutivePasses: Int = 0,
    val hasDrawnThisTurn: Boolean = false,
    val drawRule: DrawRule = DrawRule.DRAW_UNTIL_PLAYABLE,
    val initialTilesPerPlayer: Int = 7,
    val playerCount: Int = 2,
    val playerPassedOnNumbers: Set<Int> = emptySet(),
    val opponentPassedOnNumbers: Set<Int> = emptySet(),
    val drawnByPlayerCount: Int = 0,
    val drawnByOpponentCount: Int = 0,
    val status: SessionStatus = SessionStatus.ACTIVE,
    val endReason: GameEndReason = GameEndReason.NONE,
    val lastMoveSummary: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val playerPoints: Int
        get() = playerHand.sumOf { it.points }

    val boardPoints: Int
        get() = boardTiles.sumOf { it.points }

    val isBoardEmpty: Boolean
        get() = boardTiles.isEmpty() && leftOpenEnd == null && rightOpenEnd == null
}
