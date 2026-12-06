package com.domino.aiassistant.vision

import android.graphics.RectF
import com.domino.aiassistant.engine.DominoTile
import com.domino.aiassistant.engine.TileZone

enum class TileOrientation {
    VERTICAL,
    HORIZONTAL,
    UNKNOWN
}

data class DetectedDominoTile(
    val detectionId: String,
    val tile: DominoTile,
    val zone: TileZone,
    val orientation: TileOrientation,
    val boundsNormalized: RectF,
    val leftHalfConfidence: Float,
    val rightHalfConfidence: Float,
    val confidence: Float,
    val isManuallyCorrected: Boolean = false
) {
    val isLowConfidence: Boolean
        get() = !isManuallyCorrected && confidence < 0.75f
}

data class GameScreenDetectionResult(
    val isGameScreen: Boolean,
    val confidence: Float,
    val tableScore: Float,
    val rackScore: Float,
    val boardRegionNormalized: RectF,
    val handRegionNormalized: RectF
)

data class BoardChainResult(
    val orderedTiles: List<DetectedDominoTile>,
    val leftOpenEnd: Int?,
    val rightOpenEnd: Int?,
    val hasInconsistency: Boolean,
    val inconsistencyMessage: String? = null
)

data class ManualTileCorrection(
    val detectionId: String,
    val newLeftPip: Int? = null,
    val newRightPip: Int? = null,
    val removeDetection: Boolean = false
)

data class ExtractedVisionState(
    val timestampMs: Long = System.currentTimeMillis(),
    val processingTimeMs: Long = 0L,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val isGameScreen: Boolean = false,
    val screenConfidence: Float = 0f,
    val handTiles: List<DetectedDominoTile> = emptyList(),
    val boardTiles: List<DetectedDominoTile> = emptyList(),
    val leftOpenEnd: Int? = null,
    val rightOpenEnd: Int? = null,
    val lowConfidenceTiles: List<DetectedDominoTile> = emptyList(),
    val trustedHandTiles: List<DominoTile> = emptyList(),
    val trustedBoardTiles: List<DominoTile> = emptyList(),
    val hasInconsistency: Boolean = false,
    val inconsistencyReason: String? = null,
    val confidenceThresholdUsed: Float = 0.75f
) {
    val requiresManualReview: Boolean
        get() = lowConfidenceTiles.isNotEmpty() || hasInconsistency
}
