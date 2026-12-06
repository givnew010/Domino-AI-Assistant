package com.domino.aiassistant.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.domino.aiassistant.capture.CaptureRuntimeState
import com.domino.aiassistant.capture.CaptureStatus
import com.domino.aiassistant.engine.AppLanguage
import com.domino.aiassistant.engine.DominoMove
import com.domino.aiassistant.engine.GameState
import com.domino.aiassistant.engine.OverlaySize
import com.domino.aiassistant.engine.PlaySide
import com.domino.aiassistant.strategy.StrategyExplanationFormatter
import com.domino.aiassistant.strategy.StrategyRecommendation
import com.domino.aiassistant.vision.ExtractedVisionState
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Lightweight, high-contrast floating overlay card rendered over WePlay via WindowManager.
 * Supports drag repositioning, minimize/expand, size preset cycling, opening full analysis, and closing.
 */
@SuppressLint("ViewConstructor")
class FloatingOverlayView(
    context: Context,
    private val onDragDelta: (dx: Int, dy: Int) -> Unit,
    private val onToggleMinimize: () -> Unit,
    private val onCycleSize: () -> Unit,
    private val onOpenAnalysis: () -> Unit,
    private val onCloseAssistant: () -> Unit
) : LinearLayout(context) {

    private val headerRow: LinearLayout
    private val statusDot: View
    private val titleView: TextView
    private val btnMinimize: ImageButton
    private val btnResize: ImageButton
    private val btnOpenAnalysis: ImageButton
    private val btnClose: ImageButton

    private val bodyContainer: LinearLayout
    private val primaryLine: TextView
    private val secondaryLine: TextView
    private val telemetryLine: TextView

    private var minimized: Boolean = false
    private var currentSize: OverlaySize = OverlaySize.MEDIUM
    private var currentLanguage: AppLanguage = AppLanguage.AR

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()

    init {
        orientation = VERTICAL
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#EE101B2E"))
            setStroke(dp(1), Color.parseColor("#60B5FF"))
        }
        elevation = dp(10).toFloat()

        // Header bar (draggable)
        headerRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }

        statusDot = View(context).apply {
            val dotSize = dp(10)
            layoutParams = LayoutParams(dotSize, dotSize).apply {
                marginEnd = dp(8)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2DD4BF"))
            }
        }

        titleView = TextView(context).apply {
            text = "Domino AI"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }

        btnOpenAnalysis = makeActionButton(android.R.drawable.ic_menu_info_details, "Open analysis") {
            onOpenAnalysis()
        }
        btnResize = makeActionButton(android.R.drawable.ic_menu_crop, "Resize overlay") {
            onCycleSize()
        }
        btnMinimize = makeActionButton(android.R.drawable.arrow_up_float, "Minimize") {
            onToggleMinimize()
        }
        btnClose = makeActionButton(android.R.drawable.ic_menu_close_clear_cancel, "Close assistant") {
            onCloseAssistant()
        }

        headerRow.addView(statusDot)
        headerRow.addView(titleView)
        headerRow.addView(btnOpenAnalysis)
        headerRow.addView(btnResize)
        headerRow.addView(btnMinimize)
        headerRow.addView(btnClose)

        attachDragListener(headerRow)

        bodyContainer = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
            }
        }

        primaryLine = TextView(context).apply {
            setTextColor(Color.parseColor("#E9EFF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
        }

        secondaryLine = TextView(context).apply {
            setTextColor(Color.parseColor("#A3B3C9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4)
            }
        }

        telemetryLine = TextView(context).apply {
            setTextColor(Color.parseColor("#60B5FF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.MONOSPACE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            }
        }

        bodyContainer.addView(primaryLine)
        bodyContainer.addView(secondaryLine)
        bodyContainer.addView(telemetryLine)

        addView(headerRow)
        addView(bodyContainer)
        applySizeAndLanguage(OverlaySize.MEDIUM, AppLanguage.AR, false)
    }

    private fun makeActionButton(
        iconRes: Int,
        desc: String,
        onClick: () -> Unit
    ): ImageButton {
        return ImageButton(context).apply {
            val size = dp(32)
            layoutParams = LayoutParams(size, size).apply {
                marginStart = dp(2)
            }
            setImageResource(iconRes)
            setColorFilter(Color.parseColor("#D6ECFF"))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = desc
            setOnClickListener { onClick() }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragListener(target: View) {
        var lastRawX = 0f
        var lastRawY = 0f
        var isDragging = false

        target.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    isDragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - lastRawX).toInt()
                    val dy = (event.rawY - lastRawY).toInt()
                    if (abs(dx) > 2 || abs(dy) > 2) {
                        isDragging = true
                        onDragDelta(dx, dy)
                        lastRawX = event.rawX
                        lastRawY = event.rawY
                    }
                    true
                }

                MotionEvent.ACTION_UP -> isDragging
                else -> false
            }
        }
    }

    fun render(
        captureState: CaptureRuntimeState,
        visionState: ExtractedVisionState? = null,
        gameState: GameState? = null,
        playableMoves: List<DominoMove> = emptyList(),
        recommendation: StrategyRecommendation? = null,
        size: OverlaySize,
        language: AppLanguage,
        isMinimized: Boolean
    ) {
        applySizeAndLanguage(size, language, isMinimized)

        val dotColor = when {
            visionState?.requiresManualReview == true -> Color.parseColor("#F59E0B")
            recommendation?.bestMove != null -> Color.parseColor("#10B981")
            visionState?.isGameScreen == true -> Color.parseColor("#10B981")
            captureState.status == CaptureStatus.CAPTURING -> Color.parseColor("#10B981")
            captureState.status == CaptureStatus.STARTING -> Color.parseColor("#F59E0B")
            captureState.status == CaptureStatus.ERROR -> Color.parseColor("#EF4444")
            else -> Color.parseColor("#60B5FF")
        }
        (statusDot.background as? GradientDrawable)?.setColor(dotColor)

        val t = captureState.telemetry
        val isArabic = language == AppLanguage.AR
        val best = recommendation?.bestMove

        primaryLine.text = when {
            visionState?.isGameScreen == true && best != null -> {
                val sideLabel = StrategyExplanationFormatter.formatSideShort(best.move.side, language)
                val winPct = (best.winProbability * 100f).roundToInt()
                val tileText = best.move.tile?.id ?: sideLabel
                if (best.move.isPlayTile) {
                    if (isArabic) {
                        "أفضل نقلة: [$tileText] ← $sideLabel • فوز $winPct%"
                    } else {
                        "Best: [$tileText] -> $sideLabel • Win $winPct%"
                    }
                } else {
                    if (isArabic) {
                        "التوصية: $sideLabel • فوز $winPct%"
                    } else {
                        "Action: $sideLabel • Win $winPct%"
                    }
                }
            }

            visionState?.isGameScreen == true -> {
                val l = (gameState?.leftOpenEnd ?: visionState.leftOpenEnd)?.toString() ?: "—"
                val r = (gameState?.rightOpenEnd ?: visionState.rightOpenEnd)?.toString() ?: "—"
                val handCount = gameState?.playerHand?.size ?: visionState.handTiles.size
                val oppCount = gameState?.opponentTileCount ?: 0
                if (isArabic) {
                    "الأطراف: [$l | $r] • يدك: $handCount • الخصم: $oppCount"
                } else {
                    "Ends: [$l | $r] • Hand: $handCount • Opp: $oppCount"
                }
            }

            captureState.status == CaptureStatus.CAPTURING -> if (isArabic) {
                "التقاط نشط — بانتظار ظهور طاولة الضومنة"
            } else {
                "Capture active — awaiting Domino table"
            }

            captureState.status == CaptureStatus.STARTING -> if (isArabic) {
                "جاري تهيئة التقاط الشاشة..."
            } else {
                "Initializing screen capture..."
            }

            captureState.status == CaptureStatus.ERROR -> captureState.errorMessage ?: if (isArabic) {
                "تعذر التقاط الشاشة"
            } else {
                "Screen capture error"
            }

            else -> if (isArabic) {
                "النافذة العائمة جاهزة"
            } else {
                "Floating overlay ready"
            }
        }

        secondaryLine.text = when {
            visionState?.requiresManualReview == true -> if (isArabic) {
                "تنبيه: قطع بثقة منخفضة (${visionState.lowConfidenceTiles.size}) — افتح التحليل للتصحيح"
            } else {
                "Alert: ${visionState.lowConfidenceTiles.size} low-confidence tile(s) — open Analysis to verify"
            }

            visionState?.isGameScreen == true && best != null -> {
                val reasonText = StrategyExplanationFormatter.formatReasons(best.reasons.take(1), language)
                val alt = recommendation.alternatives.firstOrNull()
                val altText = if (alt != null && alt.move.tile != null) {
                    val altSide = StrategyExplanationFormatter.formatSideShort(alt.move.side, language)
                    val altWin = (alt.winProbability * 100f).roundToInt()
                    if (isArabic) " | بديل: ${alt.move.tile.id} ($altSide $altWin%)"
                    else " | Alt: ${alt.move.tile.id} ($altSide $altWin%)"
                } else {
                    ""
                }
                "$reasonText$altText"
            }

            visionState?.isGameScreen == true && playableMoves.isNotEmpty() -> {
                val tileMoves = playableMoves.filter { it.isPlayTile }
                if (tileMoves.isNotEmpty()) {
                    val moveSummary = tileMoves.take(3).joinToString(" ، ") { move ->
                        val sideShort = when (move.side) {
                            PlaySide.LEFT -> if (isArabic) "يسار" else "L"
                            PlaySide.RIGHT -> if (isArabic) "يمين" else "R"
                            PlaySide.CENTER -> if (isArabic) "وسط" else "C"
                            else -> ""
                        }
                        "${move.tile?.id}($sideShort)"
                    }
                    if (isArabic) "حركات متاحة (${tileMoves.size}): $moveSummary"
                    else "Playable (${tileMoves.size}): $moveSummary"
                } else {
                    val action = playableMoves.first().side
                    if (action == PlaySide.DRAW) {
                        if (isArabic) "لا توجد قطعة مناسبة — اسحب من السوق"
                        else "No match — Draw from market"
                    } else {
                        if (isArabic) "لا توجد قطعة مناسبة — تمرير الدور (Pass)"
                        else "No match — Pass turn"
                    }
                }
            }

            visionState?.isGameScreen == true -> if (isArabic) {
                "القطع: ${visionState.trustedHandTiles.joinToString(" ") { it.id }.ifEmpty { "—" }}"
            } else {
                "Hand: ${visionState.trustedHandTiles.joinToString(" ") { it.id }.ifEmpty { "—" }}"
            }

            else -> if (isArabic) {
                "افتح لعبة الضومنة داخل WePlay ليبدأ التعرف التلقائي"
            } else {
                "Open Domino inside WePlay to start automatic recognition"
            }
        }

        telemetryLine.text = if (visionState != null && visionState.isGameScreen) {
            if (recommendation != null) {
                val modeStr = StrategyExplanationFormatter.formatModeLabel(recommendation.mode, language)
                val confPct = (recommendation.confidence * 100f).roundToInt()
                val l = (gameState?.leftOpenEnd ?: visionState.leftOpenEnd)?.toString() ?: "—"
                val r = (gameState?.rightOpenEnd ?: visionState.rightOpenEnd)?.toString() ?: "—"
                "[$l|$r] • $modeStr • $confPct% • ${recommendation.computationTimeMs}ms"
            } else {
                val mkt = gameState?.marketTileCount ?: 0
                val unk = gameState?.unknownTiles?.size ?: 0
                if (isArabic) {
                    "السوق=$mkt • مجهول=$unk • ${visionState.processingTimeMs}ms"
                } else {
                    "mkt=$mkt • unknown=$unk • ${visionState.processingTimeMs}ms"
                }
            }
        } else if (t.frameWidth > 0) {
            "${t.frameWidth}x${t.frameHeight} • frames=${t.frameCount} • ${t.lastProcessingDurationMs}ms"
        } else {
            if (isArabic) "بانتظار الإطار الأول..." else "Awaiting first frame..."
        }
    }

    private fun applySizeAndLanguage(
        size: OverlaySize,
        language: AppLanguage,
        isMinimized: Boolean
    ) {
        currentSize = size
        currentLanguage = language
        minimized = isMinimized

        layoutDirection = if (language == AppLanguage.AR) {
            LAYOUT_DIRECTION_RTL
        } else {
            LAYOUT_DIRECTION_LTR
        }

        val targetWidthDp = when {
            isMinimized -> 196
            size == OverlaySize.COMPACT -> 220
            size == OverlaySize.MEDIUM -> 285
            else -> 340
        }
        layoutParams = ViewGroup.LayoutParams(dp(targetWidthDp), LayoutParams.WRAP_CONTENT)

        bodyContainer.visibility = if (isMinimized) View.GONE else View.VISIBLE
        secondaryLine.visibility = if (size == OverlaySize.COMPACT) View.GONE else View.VISIBLE
        telemetryLine.visibility = if (size == OverlaySize.EXPANDED || !isMinimized) View.VISIBLE else View.GONE

        btnMinimize.setImageResource(
            if (isMinimized) android.R.drawable.arrow_down_float
            else android.R.drawable.arrow_up_float
        )
    }
}
