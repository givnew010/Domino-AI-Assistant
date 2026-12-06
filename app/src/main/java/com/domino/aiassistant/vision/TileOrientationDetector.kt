package com.domino.aiassistant.vision

import android.graphics.Rect

/**
 * Determines whether a tile bounding box is horizontal or vertical using
 * aspect ratio and internal divider line energy.
 */
class TileOrientationDetector {

    fun detectOrientation(frame: ProcessedFrame, rect: Rect): TileOrientation {
        val w = rect.width().coerceAtLeast(1)
        val h = rect.height().coerceAtLeast(1)
        val aspect = w.toFloat() / h.toFloat()

        return when {
            aspect >= 1.28f -> TileOrientation.HORIZONTAL
            aspect <= 0.78f -> TileOrientation.VERTICAL
            else -> {
                // Ambiguous near-square crop: compare central vertical vs horizontal divider darkness
                val hEnergy = measureHorizontalDividerContrast(frame, rect)
                val vEnergy = measureVerticalDividerContrast(frame, rect)
                if (hEnergy >= vEnergy) TileOrientation.VERTICAL else TileOrientation.HORIZONTAL
            }
        }
    }

    private fun measureHorizontalDividerContrast(frame: ProcessedFrame, rect: Rect): Float {
        val midY = rect.centerY().coerceIn(1, frame.height - 2)
        val xStart = (rect.left + rect.width() * 0.2f).toInt().coerceIn(0, frame.width - 1)
        val xEnd = (rect.right - rect.width() * 0.2f).toInt().coerceIn(xStart + 1, frame.width)
        var diffSum = 0f
        var count = 0
        for (x in xStart until xEnd) {
            val midLum = frame.luminanceAt(x, midY)
            val neighborLum = (frame.luminanceAt(x, midY - 2) + frame.luminanceAt(x, midY + 2)) / 2
            diffSum += (neighborLum - midLum).coerceAtLeast(0)
            count++
        }
        return if (count == 0) 0f else diffSum / count
    }

    private fun measureVerticalDividerContrast(frame: ProcessedFrame, rect: Rect): Float {
        val midX = rect.centerX().coerceIn(1, frame.width - 2)
        val yStart = (rect.top + rect.height() * 0.2f).toInt().coerceIn(0, frame.height - 1)
        val yEnd = (rect.bottom - rect.height() * 0.2f).toInt().coerceIn(yStart + 1, frame.height)
        var diffSum = 0f
        var count = 0
        for (y in yStart until yEnd) {
            val midLum = frame.luminanceAt(midX, y)
            val neighborLum = (frame.luminanceAt(midX - 2, y) + frame.luminanceAt(midX + 2, y)) / 2
            diffSum += (neighborLum - midLum).coerceAtLeast(0)
            count++
        }
        return if (count == 0) 0f else diffSum / count
    }
}
