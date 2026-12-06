package com.domino.aiassistant.overlay

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.domino.aiassistant.DominoAssistantApplication
import com.domino.aiassistant.capture.CaptureStateHolder
import com.domino.aiassistant.engine.DominoGameEngine
import com.domino.aiassistant.engine.GameStateHolder
import com.domino.aiassistant.strategy.StrategyRecommendation
import com.domino.aiassistant.strategy.StrategyStateHolder
import com.domino.aiassistant.vision.VisionStateHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class FloatingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gameEngine = DominoGameEngine()
    private lateinit var controller: FloatingController
    private var stateSyncJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as? DominoAssistantApplication
        controller = FloatingController(
            context = this,
            onSizeChanged = { newSize ->
                app?.let { dominoApp ->
                    serviceScope.launch {
                        dominoApp.container.preferencesRepository.updateSettings {
                            it.copy(overlaySize = newSize)
                        }
                    }
                }
            }
        )

        app?.let { dominoApp ->
            stateSyncJob = serviceScope.launch {
                combine(
                    CaptureStateHolder.state,
                    VisionStateHolder.state,
                    GameStateHolder.state,
                    StrategyStateHolder.state,
                    dominoApp.container.preferencesRepository.settingsFlow
                ) { captureState, visionState, gameState, recommendation, settings ->
                    OverlaySyncPayload(
                        captureState = captureState,
                        visionState = visionState,
                        gameState = gameState,
                        recommendation = recommendation,
                        size = settings.overlaySize,
                        language = settings.language
                    )
                }.collect { payload ->
                    val moves = payload.gameState?.let { gameEngine.getPlayableMoves(it) } ?: emptyList()
                    controller.update(
                        captureState = payload.captureState,
                        visionState = payload.visionState,
                        gameState = payload.gameState,
                        playableMoves = moves,
                        recommendation = payload.recommendation,
                        size = payload.size,
                        language = payload.language
                    )
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                controller.hide()
                stopSelf()
            }

            else -> {
                if (!controller.show()) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stateSyncJob?.cancel()
        controller.hide()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private data class OverlaySyncPayload(
        val captureState: com.domino.aiassistant.capture.CaptureRuntimeState,
        val visionState: com.domino.aiassistant.vision.ExtractedVisionState?,
        val gameState: com.domino.aiassistant.engine.GameState?,
        val recommendation: StrategyRecommendation?,
        val size: com.domino.aiassistant.engine.OverlaySize,
        val language: com.domino.aiassistant.engine.AppLanguage
    )

    companion object {
        const val ACTION_SHOW = "com.domino.aiassistant.overlay.ACTION_SHOW"
        const val ACTION_HIDE = "com.domino.aiassistant.overlay.ACTION_HIDE"
    }
}
