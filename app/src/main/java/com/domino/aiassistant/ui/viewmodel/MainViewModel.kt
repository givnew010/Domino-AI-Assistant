package com.domino.aiassistant.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.domino.aiassistant.capture.CaptureManager
import com.domino.aiassistant.capture.CaptureRuntimeState
import com.domino.aiassistant.capture.CaptureStateHolder
import com.domino.aiassistant.capture.CaptureStatus
import com.domino.aiassistant.data.database.AnalysisResultEntity
import com.domino.aiassistant.data.database.DetectedTileEntity
import com.domino.aiassistant.data.database.GameSessionEntity
import com.domino.aiassistant.data.database.MoveHistoryEntity
import com.domino.aiassistant.data.database.PerformanceStatsTuple
import com.domino.aiassistant.data.repository.DominoRepository
import com.domino.aiassistant.engine.AppLanguage
import com.domino.aiassistant.engine.AssistantRuntimeStatus
import com.domino.aiassistant.engine.AssistantSettings
import com.domino.aiassistant.engine.DominoGameEngine
import com.domino.aiassistant.engine.DominoMove
import com.domino.aiassistant.engine.DrawRule
import com.domino.aiassistant.engine.GameState
import com.domino.aiassistant.engine.GameStateHolder
import com.domino.aiassistant.engine.GameStateTracker
import com.domino.aiassistant.engine.OverlaySize
import com.domino.aiassistant.engine.PermissionStatus
import com.domino.aiassistant.engine.ThemeMode
import com.domino.aiassistant.strategy.RecommendationEngine
import com.domino.aiassistant.strategy.StrategyRecommendation
import com.domino.aiassistant.strategy.StrategyStateHolder
import com.domino.aiassistant.vision.ExtractedVisionState
import com.domino.aiassistant.vision.GameStateExtractor
import com.domino.aiassistant.vision.ManualTileCorrection
import com.domino.aiassistant.vision.VisionStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MainUiState(
    val settings: AssistantSettings = AssistantSettings(),
    val permissionStatus: PermissionStatus = PermissionStatus(),
    val runtimeStatus: AssistantRuntimeStatus = AssistantRuntimeStatus(),
    val captureState: CaptureRuntimeState = CaptureRuntimeState(),
    val visionState: ExtractedVisionState? = null,
    val gameState: GameState? = null,
    val playableMoves: List<DominoMove> = emptyList(),
    val recommendation: StrategyRecommendation? = null,
    val latestSession: GameSessionEntity? = null,
    val allSessions: List<GameSessionEntity> = emptyList(),
    val latestAnalysis: AnalysisResultEntity? = null,
    val detectedTiles: List<DetectedTileEntity> = emptyList(),
    val selectedSessionId: Long? = null,
    val selectedSessionMoves: List<MoveHistoryEntity> = emptyList(),
    val performanceStats: PerformanceStatsTuple = PerformanceStatsTuple(),
    val statusBannerMessage: String? = null,
    val pendingRoute: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val repository: DominoRepository,
    private val gameStateExtractor: GameStateExtractor = GameStateExtractor(),
    private val gameEngine: DominoGameEngine = DominoGameEngine(),
    private val gameStateTracker: GameStateTracker = GameStateTracker(gameEngine),
    private val recommendationEngine: RecommendationEngine = RecommendationEngine(gameEngine)
) : ViewModel() {

    private val permissionStatusFlow = MutableStateFlow(PermissionStatus())
    private val selectedSessionIdFlow = MutableStateFlow<Long?>(null)
    private val statusBannerMessageFlow = MutableStateFlow<String?>(null)
    private val pendingRouteFlow = MutableStateFlow<String?>(null)

    private val detectedTilesFlow = repository.latestSession.flatMapLatest { session ->
        if (session == null) flowOf(emptyList())
        else repository.observeDetectedTiles(session.id)
    }

    private val selectedMovesFlow = selectedSessionIdFlow.flatMapLatest { sessionId ->
        if (sessionId == null) flowOf(emptyList())
        else repository.observeMoves(sessionId)
    }

    private val coreDataFlow = combine(
        repository.settings,
        permissionStatusFlow,
        CaptureStateHolder.state,
        VisionStateHolder.state,
        GameStateHolder.state,
        StrategyStateHolder.state,
        repository.allSessions
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        CoreDataBundle(
            settings = arr[0] as AssistantSettings,
            permissions = arr[1] as PermissionStatus,
            captureState = arr[2] as CaptureRuntimeState,
            visionState = arr[3] as ExtractedVisionState?,
            gameState = arr[4] as GameState?,
            recommendation = arr[5] as StrategyRecommendation?,
            allSessions = arr[6] as List<GameSessionEntity>
        )
    }

    private val analysisDataFlow = combine(
        repository.latestSession,
        repository.latestAnalysis,
        detectedTilesFlow,
        selectedSessionIdFlow,
        selectedMovesFlow,
        repository.performanceStats
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        AnalysisDataBundle(
            latestSession = arr[0] as GameSessionEntity?,
            latestAnalysis = arr[1] as AnalysisResultEntity?,
            detectedTiles = arr[2] as List<DetectedTileEntity>,
            selectedSessionId = arr[3] as Long?,
            selectedSessionMoves = arr[4] as List<MoveHistoryEntity>,
            performanceStats = arr[5] as PerformanceStatsTuple
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        coreDataFlow,
        analysisDataFlow,
        statusBannerMessageFlow,
        pendingRouteFlow
    ) { core, analysis, banner, pendingRoute ->
        val isActive = core.captureState.status == CaptureStatus.CAPTURING ||
            core.captureState.status == CaptureStatus.STARTING ||
            core.captureState.isOverlayVisible
        val effectiveGameState = core.gameState?.let { gs ->
            if (gs.drawRule != core.settings.drawRule ||
                gs.initialTilesPerPlayer != core.settings.initialTilesPerPlayer ||
                gs.playerCount != core.settings.playerCount
            ) {
                gs.copy(
                    drawRule = core.settings.drawRule,
                    initialTilesPerPlayer = core.settings.initialTilesPerPlayer,
                    playerCount = core.settings.playerCount
                )
            } else {
                gs
            }
        }
        val playableMoves = effectiveGameState?.let { gameEngine.getPlayableMoves(it) } ?: emptyList()

        MainUiState(
            settings = core.settings,
            permissionStatus = core.permissions.copy(
                mediaProjectionReady = core.captureState.status == CaptureStatus.CAPTURING
            ),
            runtimeStatus = AssistantRuntimeStatus(isArmed = isActive),
            captureState = core.captureState,
            visionState = core.visionState,
            gameState = effectiveGameState,
            playableMoves = playableMoves,
            recommendation = core.recommendation,
            latestSession = analysis.latestSession,
            allSessions = core.allSessions,
            latestAnalysis = analysis.latestAnalysis,
            detectedTiles = analysis.detectedTiles,
            selectedSessionId = analysis.selectedSessionId,
            selectedSessionMoves = analysis.selectedSessionMoves,
            performanceStats = analysis.performanceStats,
            statusBannerMessage = banner,
            pendingRoute = pendingRoute
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState()
    )

    fun refreshPermissions(context: Context) {
        permissionStatusFlow.value = CaptureManager.checkPermissions(context)
    }

    fun requestMissingPermissionsMessage() {
        statusBannerMessageFlow.value =
            if (uiState.value.settings.language == AppLanguage.AR) {
                "يرجى منح صلاحية النافذة العائمة أولاً ثم السماح بالتقاط الشاشة."
            } else {
                "Please grant the Floating Overlay permission first, then approve Screen Capture."
            }
    }

    fun onMediaProjectionGranted(context: Context, resultCode: Int, data: Intent) {
        statusBannerMessageFlow.value = null
        CaptureManager.startCaptureService(context, resultCode, data)
        refreshPermissions(context)
    }

    fun onMediaProjectionDenied() {
        statusBannerMessageFlow.value =
            if (uiState.value.settings.language == AppLanguage.AR) {
                "تم رفض صلاحية التقاط الشاشة. يمكنك إعادة المحاولة في أي وقت."
            } else {
                "Screen capture permission was declined. You can retry anytime."
            }
    }

    fun stopAssistant(context: Context) {
        CaptureManager.stopAllServices(context)
        statusBannerMessageFlow.value = null
        refreshPermissions(context)
    }

    fun toggleFloatingOverlayPreview(context: Context) {
        if (!permissionStatusFlow.value.canDrawOverlays) {
            requestMissingPermissionsMessage()
            return
        }
        if (uiState.value.captureState.isOverlayVisible) {
            CaptureManager.stopFloatingOverlay(context)
        } else {
            CaptureManager.startFloatingOverlayOnly(context)
        }
    }

    fun analyzeScreenshotUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val currentSettings = uiState.value.settings
            val threshold = currentSettings.recognitionConfidenceThreshold
            val extracted = withContext(Dispatchers.IO) {
                val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                } ?: return@withContext null
                try {
                    gameStateExtractor.extract(bitmap, threshold)
                } finally {
                    bitmap.recycle()
                }
            }
            if (extracted != null) {
                VisionStateHolder.update(extracted)
                val derivedGameState = gameStateTracker.processVisionState(extracted, currentSettings)
                val rec = derivedGameState?.let { gs ->
                    withContext(Dispatchers.Default) {
                        recommendationEngine.recommend(gs, currentSettings.simulationCount)
                    }
                }
                if (rec != null) {
                    StrategyStateHolder.update(rec)
                }
                persistVisionSnapshot(extracted, derivedGameState, rec)
            }
        }
    }

    fun correctDetectedTile(correction: ManualTileCorrection) {
        val current = VisionStateHolder.state.value ?: return
        val currentSettings = uiState.value.settings
        val updated = gameStateExtractor.applyManualCorrection(current, correction)
        VisionStateHolder.update(updated)
        val derivedGameState = gameStateTracker.processVisionState(updated, currentSettings)
        viewModelScope.launch {
            val rec = derivedGameState?.let { gs ->
                withContext(Dispatchers.Default) {
                    recommendationEngine.recommend(gs, currentSettings.simulationCount)
                }
            }
            if (rec != null) {
                StrategyStateHolder.update(rec)
            }
            persistVisionSnapshot(updated, derivedGameState, rec)
        }
    }

    fun adjustOpponentTileCount(delta: Int) {
        val current = GameStateHolder.state.value ?: return
        val nextCount = (current.opponentTileCount + delta).coerceIn(0, current.unknownTiles.size)
        val updatedState = gameStateTracker.overrideOpponentCount(nextCount) ?: return
        val simCount = uiState.value.settings.simulationCount
        viewModelScope.launch {
            val rec = withContext(Dispatchers.Default) {
                recommendationEngine.recommend(updatedState, simCount)
            }
            StrategyStateHolder.update(rec)
        }
    }

    private suspend fun persistVisionSnapshot(
        state: ExtractedVisionState,
        gameState: GameState? = GameStateHolder.state.value,
        recommendation: StrategyRecommendation? = StrategyStateHolder.state.value
    ) {
        if (!state.isGameScreen) return
        val sessionId = repository.createSession(
            GameSessionEntity(
                playerCount = uiState.value.settings.playerCount,
                initialTileCount = uiState.value.settings.initialTilesPerPlayer,
                drawRule = uiState.value.settings.drawRule.name,
                status = gameState?.status?.name ?: "ACTIVE",
                notes = "Vision scan (${state.handTiles.size} hand, ${state.boardTiles.size} board)"
            )
        )
        val entities = (state.handTiles + state.boardTiles).map { det ->
            DetectedTileEntity(
                sessionId = sessionId,
                leftPip = det.tile.left,
                rightPip = det.tile.right,
                zone = det.zone.name,
                confidence = det.confidence,
                isManuallyCorrected = det.isManuallyCorrected
            )
        }
        if (entities.isNotEmpty()) {
            repository.saveDetectedTiles(entities)
        }
        val best = recommendation?.bestMove
        val totalMs = state.processingTimeMs + (recommendation?.computationTimeMs ?: 0L)
        repository.saveAnalysisResult(
            AnalysisResultEntity(
                sessionId = sessionId,
                leftOpenEnd = gameState?.leftOpenEnd ?: state.leftOpenEnd,
                rightOpenEnd = gameState?.rightOpenEnd ?: state.rightOpenEnd,
                playerTileCount = gameState?.playerHand?.size ?: state.handTiles.size,
                opponentTileCount = gameState?.opponentTileCount ?: 0,
                marketTileCount = gameState?.marketTileCount ?: 0,
                bestMoveTileId = best?.move?.tile?.id ?: best?.move?.side?.name,
                bestMoveSide = best?.move?.side?.name,
                winProbability = best?.winProbability,
                simulationCount = uiState.value.settings.simulationCount,
                processingTimeMs = totalMs,
                summaryText = if (best != null) {
                    val tileLabel = best.move.tile?.id ?: best.move.side.name
                    val pct = (best.winProbability * 100f).toInt()
                    "Best: $tileLabel (${best.move.side.name}) • Win $pct% • [${state.leftOpenEnd ?: "-"}|${state.rightOpenEnd ?: "-"}]"
                } else {
                    "Ends [${state.leftOpenEnd ?: "-"}|${state.rightOpenEnd ?: "-"}], hand=${state.handTiles.size}, opp=${gameState?.opponentTileCount ?: 0}"
                }
            )
        )
    }

    fun requestNavigateTo(route: String?) {
        if (!route.isNullOrBlank()) {
            pendingRouteFlow.value = route
        }
    }

    fun consumePendingRoute() {
        pendingRouteFlow.value = null
    }

    fun selectSession(sessionId: Long?) {
        selectedSessionIdFlow.value =
            if (selectedSessionIdFlow.value == sessionId) null else sessionId
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            if (selectedSessionIdFlow.value == sessionId) {
                selectedSessionIdFlow.value = null
            }
            repository.deleteSession(sessionId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            selectedSessionIdFlow.value = null
            repository.clearHistory()
        }
    }

    fun updatePlayerCount(count: Int) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(playerCount = count) }
        }
    }

    fun updateInitialTiles(count: Int) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(initialTilesPerPlayer = count) }
        }
    }

    fun updateDrawRule(rule: DrawRule) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(drawRule = rule) }
        }
    }

    fun updateSimulationCount(count: Int) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(simulationCount = count) }
        }
    }

    fun updateFrameRefreshInterval(intervalMs: Long) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(frameRefreshIntervalMs = intervalMs) }
        }
    }

    fun updateConfidenceThreshold(threshold: Float) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(recognitionConfidenceThreshold = threshold) }
        }
    }

    fun updateOverlaySize(size: OverlaySize) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(overlaySize = size) }
        }
    }

    fun updateLanguage(language: AppLanguage) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(language = language) }
        }
    }

    fun updateThemeMode(themeMode: ThemeMode) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(themeMode = themeMode) }
        }
    }

    fun resetSettings() {
        viewModelScope.launch {
            repository.resetSettings()
        }
    }

    private data class CoreDataBundle(
        val settings: AssistantSettings,
        val permissions: PermissionStatus,
        val captureState: CaptureRuntimeState,
        val visionState: ExtractedVisionState?,
        val gameState: GameState?,
        val recommendation: StrategyRecommendation?,
        val allSessions: List<GameSessionEntity>
    )

    private data class AnalysisDataBundle(
        val latestSession: GameSessionEntity?,
        val latestAnalysis: AnalysisResultEntity?,
        val detectedTiles: List<DetectedTileEntity>,
        val selectedSessionId: Long?,
        val selectedSessionMoves: List<MoveHistoryEntity>,
        val performanceStats: PerformanceStatsTuple
    )

    companion object {
        fun provideFactory(repository: DominoRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MainViewModel(repository) as T
                }
            }
    }
}
