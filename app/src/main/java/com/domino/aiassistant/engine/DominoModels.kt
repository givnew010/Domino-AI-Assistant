package com.domino.aiassistant.engine

/**
 * Configurable draw rules when a player has no playable domino tile.
 * WePlay rules may vary by room mode, so all three modes are selectable in Settings.
 */
enum class DrawRule {
    DRAW_UNTIL_PLAYABLE,
    DRAW_ONE,
    BLOCK_NO_DRAW
}

enum class OverlaySize {
    COMPACT,
    MEDIUM,
    EXPANDED
}

enum class AppLanguage {
    AR,
    EN
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class TileZone {
    HAND,
    BOARD,
    MARKET,
    UNKNOWN
}

enum class PlaySide {
    LEFT,
    RIGHT,
    CENTER,
    DRAW,
    PASS
}

enum class MoveActor {
    PLAYER,
    OPPONENT
}

enum class SessionStatus {
    ACTIVE,
    WON,
    LOST,
    DRAW,
    ABORTED
}

/**
 * Core immutable Double-Six domino representation.
 */
data class DominoTile(
    val left: Int,
    val right: Int
) {
    init {
        require(left in 0..6) { "Left pip must be in 0..6, got $left" }
        require(right in 0..6) { "Right pip must be in 0..6, got $right" }
    }

    val id: String
        get() = "${minOf(left, right)}|${maxOf(left, right)}"

    val points: Int
        get() = left + right

    val isDouble: Boolean
        get() = left == right
}

/**
 * Persistent user-configurable settings for rules, capture cadence, AI simulations, and appearance.
 */
data class AssistantSettings(
    val playerCount: Int = 2,
    val initialTilesPerPlayer: Int = 7,
    val drawRule: DrawRule = DrawRule.DRAW_UNTIL_PLAYABLE,
    val simulationCount: Int = 500,
    val frameRefreshIntervalMs: Long = 600L,
    val recognitionConfidenceThreshold: Float = 0.75f,
    val overlaySize: OverlaySize = OverlaySize.MEDIUM,
    val language: AppLanguage = AppLanguage.AR,
    val themeMode: ThemeMode = ThemeMode.SYSTEM
)

/**
 * Real Android permission states checked against system APIs.
 */
data class PermissionStatus(
    val canDrawOverlays: Boolean = false,
    val notificationsGranted: Boolean = false,
    val notificationsRequired: Boolean = false,
    val mediaProjectionReady: Boolean = false
)

/**
 * Runtime status of the assistant modules.
 * Stage 1 tracks permission readiness and local database state honestly without mock capture output.
 */
data class AssistantRuntimeStatus(
    val isArmed: Boolean = false,
    val captureModuleImplemented: Boolean = true,
    val visionModuleImplemented: Boolean = true,
    val strategyModuleImplemented: Boolean = true
)
