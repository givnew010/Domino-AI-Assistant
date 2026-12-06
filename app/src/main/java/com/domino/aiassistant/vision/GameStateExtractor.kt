package com.domino.aiassistant.vision

import android.graphics.Bitmap
import com.domino.aiassistant.engine.DominoTile

/**
 * Orchestrates the complete Domino Vision Engine pipeline:
 * ScreenFrameProcessor -> GameScreenDetector -> HandTileDetector & BoardTileDetector
 * -> BoardChainAnalyzer -> confidence & duplicate validation -> manual correction overrides.
 */
class GameStateExtractor(
    private val frameProcessor: ScreenFrameProcessor = ScreenFrameProcessor(),
    private val gameScreenDetector: GameScreenDetector = GameScreenDetector(),
    private val handTileDetector: HandTileDetector = HandTileDetector(),
    private val boardTileDetector: BoardTileDetector = BoardTileDetector(),
    private val boardChainAnalyzer: BoardChainAnalyzer = BoardChainAnalyzer()
) {

    fun extract(
        bitmap: Bitmap,
        confidenceThreshold: Float = 0.75f
    ): ExtractedVisionState {
        val startNs = System.nanoTime()
        val prepared = frameProcessor.prepare(bitmap)
        val screenResult = gameScreenDetector.detect(prepared)

        if (!screenResult.isGameScreen) {
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            return ExtractedVisionState(
                processingTimeMs = elapsedMs,
                frameWidth = prepared.originalWidth,
                frameHeight = prepared.originalHeight,
                isGameScreen = false,
                screenConfidence = screenResult.confidence,
                confidenceThresholdUsed = confidenceThreshold
            )
        }

        val handDetections = handTileDetector.detect(prepared, screenResult.handRegionNormalized)
        val boardDetections = boardTileDetector.detect(prepared, screenResult.boardRegionNormalized)

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        return finalizeState(
            frameWidth = prepared.originalWidth,
            frameHeight = prepared.originalHeight,
            screenConfidence = screenResult.confidence,
            handTiles = handDetections,
            boardTiles = boardDetections,
            confidenceThreshold = confidenceThreshold,
            processingTimeMs = elapsedMs
        )
    }

    fun applyManualCorrection(
        currentState: ExtractedVisionState,
        correction: ManualTileCorrection
    ): ExtractedVisionState {
        val updatedHand = currentState.handTiles.mapNotNull { det ->
            applyToDetection(det, correction)
        }
        val updatedBoard = currentState.boardTiles.mapNotNull { det ->
            applyToDetection(det, correction)
        }
        return finalizeState(
            frameWidth = currentState.frameWidth,
            frameHeight = currentState.frameHeight,
            screenConfidence = currentState.screenConfidence,
            handTiles = updatedHand,
            boardTiles = updatedBoard,
            confidenceThreshold = currentState.confidenceThresholdUsed,
            processingTimeMs = currentState.processingTimeMs
        )
    }

    private fun applyToDetection(
        det: DetectedDominoTile,
        correction: ManualTileCorrection
    ): DetectedDominoTile? {
        if (det.detectionId != correction.detectionId) return det
        if (correction.removeDetection) return null
        val newLeft = (correction.newLeftPip ?: det.tile.left).coerceIn(0, 6)
        val newRight = (correction.newRightPip ?: det.tile.right).coerceIn(0, 6)
        return det.copy(
            tile = DominoTile(newLeft, newRight),
            leftHalfConfidence = 1.0f,
            rightHalfConfidence = 1.0f,
            confidence = 1.0f,
            isManuallyCorrected = true
        )
    }

    private fun finalizeState(
        frameWidth: Int,
        frameHeight: Int,
        screenConfidence: Float,
        handTiles: List<DetectedDominoTile>,
        boardTiles: List<DetectedDominoTile>,
        confidenceThreshold: Float,
        processingTimeMs: Long
    ): ExtractedVisionState {
        val allTiles = handTiles + boardTiles
        val lowConfidence = allTiles.filter { !it.isManuallyCorrected && it.confidence < confidenceThreshold }

        val trustedHand = handTiles
            .filter { it.isManuallyCorrected || it.confidence >= confidenceThreshold }
            .map { it.tile }

        val trustedBoardDetections = boardTiles
            .filter { it.isManuallyCorrected || it.confidence >= confidenceThreshold }

        val chainResult = boardChainAnalyzer.analyze(trustedBoardDetections)

        // Check for duplicate tile IDs across Double-Six set (each domino is unique)
        val seenIds = mutableSetOf<String>()
        val duplicates = mutableListOf<String>()
        for (det in allTiles) {
            if (det.isManuallyCorrected || det.confidence >= confidenceThreshold) {
                if (!seenIds.add(det.tile.id)) {
                    duplicates.add(det.tile.id)
                }
            }
        }

        val hasDup = duplicates.isNotEmpty()
        val hasInconsistency = hasDup || chainResult.hasInconsistency
        val reason = when {
            hasDup -> "تكرار قطعة في القراءة (${duplicates.joinToString(", ")}) — يرجى التصحيح اليدوي"
            chainResult.hasInconsistency -> chainResult.inconsistencyMessage
            else -> null
        }

        return ExtractedVisionState(
            processingTimeMs = processingTimeMs,
            frameWidth = frameWidth,
            frameHeight = frameHeight,
            isGameScreen = true,
            screenConfidence = screenConfidence,
            handTiles = handTiles,
            boardTiles = chainResult.orderedTiles.ifEmpty { boardTiles },
            leftOpenEnd = chainResult.leftOpenEnd,
            rightOpenEnd = chainResult.rightOpenEnd,
            lowConfidenceTiles = lowConfidence,
            trustedHandTiles = trustedHand,
            trustedBoardTiles = chainResult.orderedTiles.map { it.tile },
            hasInconsistency = hasInconsistency,
            inconsistencyReason = reason,
            confidenceThresholdUsed = confidenceThreshold
        )
    }
}
