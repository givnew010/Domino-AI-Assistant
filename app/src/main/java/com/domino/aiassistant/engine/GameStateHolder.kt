package com.domino.aiassistant.engine

import com.domino.aiassistant.vision.ExtractedVisionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared live holder for the derived Domino GameState synchronized across Vision updates,
 * MainViewModel, and FloatingService.
 */
object GameStateHolder {
    private val _state = MutableStateFlow<GameState?>(null)
    val state: StateFlow<GameState?> = _state.asStateFlow()

    fun update(gameState: GameState?) {
        _state.value = gameState
    }

    fun reset() {
        _state.value = null
    }
}

/**
 * Stateful tracker that transforms Vision extractions into consistent GameState updates
 * while preserving turn-level draw/pass history within the same round.
 */
class GameStateTracker(
    private val gameEngine: DominoGameEngine = DominoGameEngine()
) {
    private var currentState: GameState? = null

    fun processVisionState(
        visionState: ExtractedVisionState,
        settings: AssistantSettings
    ): GameState? {
        if (!visionState.isGameScreen) {
            return currentState
        }

        val next = gameEngine.fromVisionState(
            visionState = visionState,
            settings = settings,
            previousState = currentState
        )
        currentState = next
        GameStateHolder.update(next)
        return next
    }

    fun overrideOpponentCount(count: Int): GameState? {
        val state = currentState ?: return null
        val updated = gameEngine.updateOpponentTileCount(state, count)
        currentState = updated
        GameStateHolder.update(updated)
        return updated
    }

    fun reset() {
        currentState = null
        GameStateHolder.reset()
    }
}
