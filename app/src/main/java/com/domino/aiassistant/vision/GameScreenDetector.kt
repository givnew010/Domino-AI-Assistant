package com.domino.aiassistant.vision

import android.graphics.RectF

/**
 * Detects whether a captured frame represents an active WePlay Domino match
 * and locates adaptive normalized ROIs for the board playfield and player hand rack.
 */
class GameScreenDetector {

    fun detect(frame: ProcessedFrame): GameScreenDetectionResult {
        val w = frame.width
        val h = frame.height
        if (w < 40 || h < 60) {
            return GameScreenDetectionResult(
                isGameScreen = false,
                confidence = 0f,
                tableScore = 0f,
                rackScore = 0f,
                boardRegionNormalized = RectF(0.05f, 0.26f, 0.90f, 0.65f),
                handRegionNormalized = RectF(0.05f, 0.72f, 0.95f, 0.91f)
            )
        }

        // Sample row bands to adapt to aspect ratio and HUD shifts
        val rowBlueRatio = FloatArray(h)
        val rowWoodRatio = FloatArray(h)
        val xStart = (w * 0.08f).toInt()
        val xEnd = (w * 0.90f).toInt().coerceAtLeast(xStart + 1)
        val stepX = ((xEnd - xStart) / 48).coerceAtLeast(1)

        for (y in 0 until h step 2) {
            var blueCount = 0
            var woodCount = 0
            var total = 0
            for (x in xStart until xEnd step stepX) {
                total++
                if (frame.isBlueTablePixel(x, y)) blueCount++
                if (frame.isWoodenRackPixel(x, y)) woodCount++
            }
            if (total > 0) {
                val bRatio = blueCount.toFloat() / total
                val wRatio = woodCount.toFloat() / total
                rowBlueRatio[y] = bRatio
                rowWoodRatio[y] = wRatio
                if (y + 1 < h) {
                    rowBlueRatio[y + 1] = bRatio
                    rowWoodRatio[y + 1] = wRatio
                }
            }
        }

        val boardStartY = (h * 0.25f).toInt()
        val boardEndY = (h * 0.64f).toInt()
        val rackStartY = (h * 0.76f).toInt()
        val rackEndY = (h * 0.93f).toInt()

        var blueSum = 0f
        var blueRows = 0
        for (y in boardStartY until boardEndY) {
            blueSum += rowBlueRatio[y]
            blueRows++
        }
        val tableScore = if (blueRows > 0) blueSum / blueRows else 0f

        var woodSum = 0f
        var woodRows = 0
        for (y in rackStartY until rackEndY) {
            woodSum += rowWoodRatio[y]
            woodRows++
        }
        val rackScore = if (woodRows > 0) woodSum / woodRows else 0f

        // Dynamically locate wooden rack top edge so hand ROI tracks resolution changes
        var detectedRackTopY = (h * 0.78f).toInt()
        for (y in (h * 0.70f).toInt() until (h * 0.90f).toInt()) {
            if (rowWoodRatio[y] >= 0.30f) {
                detectedRackTopY = y
                break
            }
        }

        val handTopNorm = ((detectedRackTopY.toFloat() / h) - 0.08f).coerceIn(0.66f, 0.78f)
        val handBottomNorm = ((detectedRackTopY.toFloat() / h) + 0.14f).coerceIn(0.84f, 0.94f)

        // Dynamically locate board vertical bounds between opponent rack and player HUD
        val boardTopNorm = 0.26f
        val boardBottomNorm = (handTopNorm - 0.08f).coerceIn(0.56f, 0.66f)

        val combinedConfidence = (tableScore * 0.65f + rackScore * 0.35f).coerceIn(0f, 1f)
        val isGame = (tableScore >= 0.32f && rackScore >= 0.18f) || tableScore >= 0.52f

        return GameScreenDetectionResult(
            isGameScreen = isGame,
            confidence = combinedConfidence,
            tableScore = tableScore,
            rackScore = rackScore,
            boardRegionNormalized = RectF(0.05f, boardTopNorm, 0.90f, boardBottomNorm),
            handRegionNormalized = RectF(0.04f, handTopNorm, 0.96f, handBottomNorm)
        )
    }
}
