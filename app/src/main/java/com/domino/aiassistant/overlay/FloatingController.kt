package com.domino.aiassistant.overlay

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import com.domino.aiassistant.capture.CaptureManager
import com.domino.aiassistant.capture.CaptureRuntimeState
import com.domino.aiassistant.capture.CaptureStateHolder
import com.domino.aiassistant.engine.AppLanguage
import com.domino.aiassistant.engine.DominoMove
import com.domino.aiassistant.engine.GameState
import com.domino.aiassistant.engine.OverlaySize
import com.domino.aiassistant.strategy.StrategyRecommendation
import com.domino.aiassistant.ui.navigation.ROUTE_ANALYSIS
import com.domino.aiassistant.vision.ExtractedVisionState
import com.example.MainActivity

/**
 * Manages WindowManager layout parameters, attach/detach lifecycle, drag updates,
 * and state synchronization for FloatingOverlayView.
 */
class FloatingController(
    private val context: Context,
    private val onSizeChanged: (OverlaySize) -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var overlayView: FloatingOverlayView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var currentState: CaptureRuntimeState = CaptureRuntimeState()
    private var currentVisionState: ExtractedVisionState? = null
    private var currentGameState: GameState? = null
    private var currentPlayableMoves: List<DominoMove> = emptyList()
    private var currentRecommendation: StrategyRecommendation? = null
    private var currentSize: OverlaySize = OverlaySize.MEDIUM
    private var currentLanguage: AppLanguage = AppLanguage.AR
    private var isMinimized: Boolean = false

    val isAttached: Boolean
        get() = overlayView != null

    fun show(): Boolean {
        if (!Settings.canDrawOverlays(context)) return false
        if (overlayView != null) return true

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 140
        }

        val view = FloatingOverlayView(
            context = context,
            onDragDelta = { dx, dy -> updatePosition(dx, dy) },
            onToggleMinimize = {
                isMinimized = !isMinimized
                renderCurrent()
            },
            onCycleSize = {
                val next = when (currentSize) {
                    OverlaySize.COMPACT -> OverlaySize.MEDIUM
                    OverlaySize.MEDIUM -> OverlaySize.EXPANDED
                    OverlaySize.EXPANDED -> OverlaySize.COMPACT
                }
                currentSize = next
                onSizeChanged(next)
                renderCurrent()
            },
            onOpenAnalysis = {
                val intent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(EXTRA_NAVIGATE_ROUTE, ROUTE_ANALYSIS)
                }
                context.startActivity(intent)
            },
            onCloseAssistant = {
                CaptureManager.stopAllServices(context)
            }
        )

        overlayView = view
        layoutParams = params
        renderCurrent()
        windowManager.addView(view, params)
        CaptureStateHolder.setOverlayVisible(true)
        return true
    }

    fun update(
        captureState: CaptureRuntimeState,
        visionState: ExtractedVisionState? = null,
        gameState: GameState? = null,
        playableMoves: List<DominoMove> = emptyList(),
        recommendation: StrategyRecommendation? = null,
        size: OverlaySize,
        language: AppLanguage
    ) {
        currentState = captureState
        currentVisionState = visionState
        currentGameState = gameState
        currentPlayableMoves = playableMoves
        currentRecommendation = recommendation
        currentSize = size
        currentLanguage = language
        renderCurrent()
    }

    private fun renderCurrent() {
        val view = overlayView ?: return
        val params = layoutParams ?: return
        view.render(
            captureState = currentState,
            visionState = currentVisionState,
            gameState = currentGameState,
            playableMoves = currentPlayableMoves,
            recommendation = currentRecommendation,
            size = currentSize,
            language = currentLanguage,
            isMinimized = isMinimized
        )
        if (view.isAttachedToWindow) {
            windowManager.updateViewLayout(view, params)
        }
    }

    private fun updatePosition(dx: Int, dy: Int) {
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val (maxW, maxH) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            @Suppress("DEPRECATION")
            val dm = context.resources.displayMetrics
            dm.widthPixels to dm.heightPixels
        }

        params.x = (params.x + dx).coerceIn(0, (maxW - 120).coerceAtLeast(0))
        params.y = (params.y + dy).coerceIn(0, (maxH - 120).coerceAtLeast(0))
        if (view.isAttachedToWindow) {
            windowManager.updateViewLayout(view, params)
        }
    }

    fun hide() {
        val view = overlayView ?: return
        if (view.isAttachedToWindow) {
            windowManager.removeViewImmediate(view)
        }
        overlayView = null
        layoutParams = null
        CaptureStateHolder.setOverlayVisible(false)
    }

    companion object {
        const val EXTRA_NAVIGATE_ROUTE = "extra_navigate_route"
    }
}
