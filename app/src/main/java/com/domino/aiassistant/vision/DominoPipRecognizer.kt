package com.domino.aiassistant.vision

import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class PipReadResult(
    val pipCount: Int,
    val confidence: Float
)

data class TilePipReadResult(
    val firstPip: Int,
    val secondPip: Int,
    val firstConfidence: Float,
    val secondConfidence: Float
) {
    val overallConfidence: Float
        get() = min(firstConfidence, secondConfidence)
}

/**
 * Splits a domino tile into two square halves along its central divider line
 * and counts colored or dark pips (0..6) in each half via connected-component clustering.
 */
class DominoPipRecognizer {

    fun recognizeTile(
        frame: ProcessedFrame,
        tileRect: Rect,
        orientation: TileOrientation
    ): TilePipReadResult {
        val (firstHalf, secondHalf) = splitTileHalves(frame, tileRect, orientation)
        val firstResult = countPipsInHalf(frame, firstHalf)
        val secondResult = countPipsInHalf(frame, secondHalf)
        return TilePipReadResult(
            firstPip = firstResult.pipCount,
            secondPip = secondResult.pipCount,
            firstConfidence = firstResult.confidence,
            secondConfidence = secondResult.confidence
        )
    }

    internal fun splitTileHalves(
        frame: ProcessedFrame,
        rect: Rect,
        orientation: TileOrientation
    ): Pair<Rect, Rect> {
        return if (orientation == TileOrientation.HORIZONTAL) {
            val splitX = findBestVerticalSplit(frame, rect)
            val padX = (rect.width() * 0.04f).toInt().coerceAtLeast(1)
            val padY = (rect.height() * 0.08f).toInt().coerceAtLeast(1)
            val leftRect = Rect(
                (rect.left + padX).coerceAtMost(splitX - 2),
                (rect.top + padY).coerceAtMost(rect.bottom - 2),
                (splitX - 1).coerceAtLeast(rect.left + padX + 1),
                (rect.bottom - padY).coerceAtLeast(rect.top + padY + 1)
            )
            val rightRect = Rect(
                (splitX + 1).coerceAtMost(rect.right - padX - 1),
                (rect.top + padY).coerceAtMost(rect.bottom - 2),
                (rect.right - padX).coerceAtLeast(splitX + 2),
                (rect.bottom - padY).coerceAtLeast(rect.top + padY + 1)
            )
            leftRect to rightRect
        } else {
            val splitY = findBestHorizontalSplit(frame, rect)
            val padX = (rect.width() * 0.08f).toInt().coerceAtLeast(1)
            val padY = (rect.height() * 0.04f).toInt().coerceAtLeast(1)
            val topRect = Rect(
                (rect.left + padX).coerceAtMost(rect.right - 2),
                (rect.top + padY).coerceAtMost(splitY - 2),
                (rect.right - padX).coerceAtLeast(rect.left + padX + 1),
                (splitY - 1).coerceAtLeast(rect.top + padY + 1)
            )
            val bottomRect = Rect(
                (rect.left + padX).coerceAtMost(rect.right - 2),
                (splitY + 1).coerceAtMost(rect.bottom - padY - 1),
                (rect.right - padX).coerceAtLeast(rect.left + padX + 1),
                (rect.bottom - padY).coerceAtLeast(splitY + 2)
            )
            topRect to bottomRect
        }
    }

    private fun findBestHorizontalSplit(frame: ProcessedFrame, rect: Rect): Int {
        val searchTop = (rect.top + rect.height() * 0.43f).toInt().coerceIn(0, frame.height - 1)
        val searchBottom = (rect.top + rect.height() * 0.57f).toInt().coerceIn(searchTop, frame.height - 1)
        val xStart = (rect.left + rect.width() * 0.20f).toInt().coerceIn(0, frame.width - 1)
        val xEnd = (rect.right - rect.width() * 0.20f).toInt().coerceIn(xStart + 1, frame.width)

        var bestY = rect.centerY()
        var lowestAvgLum = Int.MAX_VALUE
        for (y in searchTop..searchBottom) {
            var sum = 0
            var count = 0
            for (x in xStart until xEnd) {
                sum += frame.luminanceAt(x, y)
                count++
            }
            val avg = if (count > 0) sum / count else 255
            if (avg < lowestAvgLum) {
                lowestAvgLum = avg
                bestY = y
            }
        }
        return bestY
    }

    private fun findBestVerticalSplit(frame: ProcessedFrame, rect: Rect): Int {
        val searchLeft = (rect.left + rect.width() * 0.43f).toInt().coerceIn(0, frame.width - 1)
        val searchRight = (rect.left + rect.width() * 0.57f).toInt().coerceIn(searchLeft, frame.width - 1)
        val yStart = (rect.top + rect.height() * 0.20f).toInt().coerceIn(0, frame.height - 1)
        val yEnd = (rect.bottom - rect.height() * 0.20f).toInt().coerceIn(yStart + 1, frame.height)

        var bestX = rect.centerX()
        var lowestAvgLum = Int.MAX_VALUE
        for (x in searchLeft..searchRight) {
            var sum = 0
            var count = 0
            for (y in yStart until yEnd) {
                sum += frame.luminanceAt(x, y)
                count++
            }
            val avg = if (count > 0) sum / count else 255
            if (avg < lowestAvgLum) {
                lowestAvgLum = avg
                bestX = x
            }
        }
        return bestX
    }

    internal fun countPipsInHalf(frame: ProcessedFrame, halfRect: Rect): PipReadResult {
        val left = halfRect.left.coerceIn(0, frame.width - 1)
        val top = halfRect.top.coerceIn(0, frame.height - 1)
        val right = halfRect.right.coerceIn(left + 1, frame.width)
        val bottom = halfRect.bottom.coerceIn(top + 1, frame.height)
        val w = right - left
        val h = bottom - top
        val area = w * h
        if (w < 8 || h < 8 || area <= 0) {
            return PipReadResult(0, 0.25f)
        }

        // Estimate ivory face luminance from upper quartile luminance inside the half
        val lumHist = IntArray(256)
        var ivoryPixels = 0
        for (y in top until bottom) {
            val rowOffset = y * frame.width
            for (x in left until right) {
                val c = frame.pixels[rowOffset + x]
                val lum = frame.pixelLuminance(c)
                lumHist[lum]++
                if (frame.isIvoryTilePixel(x, y)) ivoryPixels++
            }
        }

        var target = (area * 0.72f).toInt()
        var bgLum = 225
        for (v in 255 downTo 0) {
            target -= lumHist[v]
            if (target <= 0) {
                bgLum = v
                break
            }
        }

        val ivoryCoverage = ivoryPixels.toFloat() / area.toFloat()
        if (ivoryCoverage < 0.35f) {
            return PipReadResult(0, 0.30f)
        }

        // Build binary pip mask (colored pips or dark pips against ivory face)
        val mask = BooleanArray(area)
        val visited = BooleanArray(area)
        for (dy in 0 until h) {
            val rowOffset = (top + dy) * frame.width
            for (dx in 0 until w) {
                val c = frame.pixels[rowOffset + left + dx]
                val sat = frame.pixelSaturation(c)
                val lum = frame.pixelLuminance(c)
                val isColoredPip = sat >= 0.24f && lum < bgLum - 8
                val isDarkPip = lum < (bgLum - 52).coerceAtLeast(45)
                if (isColoredPip || isDarkPip) {
                    mask[dy * w + dx] = true
                }
            }
        }

        // 4-connected BFS to extract pip blobs
        val minBlobArea = max(3, (area * 0.0055f).toInt())
        val maxBlobArea = max(12, (area * 0.16f).toInt())
        val queue = IntArray(area)
        val validBlobAreas = mutableListOf<Int>()

        for (i in 0 until area) {
            if (!mask[i] || visited[i]) continue
            var head = 0
            var tail = 0
            queue[tail++] = i
            visited[i] = true

            var blobArea = 0
            var minX = w
            var maxX = 0
            var minY = h
            var maxY = 0

            while (head < tail) {
                val idx = queue[head++]
                val px = idx % w
                val py = idx / w
                blobArea++
                if (px < minX) minX = px
                if (px > maxX) maxX = px
                if (py < minY) minY = py
                if (py > maxY) maxY = py

                if (px > 0 && mask[idx - 1] && !visited[idx - 1]) {
                    visited[idx - 1] = true
                    queue[tail++] = idx - 1
                }
                if (px + 1 < w && mask[idx + 1] && !visited[idx + 1]) {
                    visited[idx + 1] = true
                    queue[tail++] = idx + 1
                }
                if (py > 0 && mask[idx - w] && !visited[idx - w]) {
                    visited[idx - w] = true
                    queue[tail++] = idx - w
                }
                if (py + 1 < h && mask[idx + w] && !visited[idx + w]) {
                    visited[idx + w] = true
                    queue[tail++] = idx + w
                }
            }

            val bw = maxX - minX + 1
            val bh = maxY - minY + 1
            val aspect = bw.toFloat() / bh.coerceAtLeast(1).toFloat()
            val touchesBorder = minX == 0 || minY == 0 || maxX == w - 1 || maxY == h - 1

            // Filter noise, border/divider lines, and oversized glare
            if (blobArea in minBlobArea..maxBlobArea && aspect in 0.40f..2.50f && !touchesBorder) {
                validBlobAreas.add(blobArea)
            }
        }

        val count = validBlobAreas.size
        if (count == 0) {
            val conf = if (ivoryCoverage >= 0.72f) 0.92f else 0.72f
            return PipReadResult(0, conf)
        }
        if (count > 6) {
            return PipReadResult(6, 0.42f)
        }

        // Check uniformity across pip blobs for confidence scoring
        val avgArea = validBlobAreas.average().toFloat()
        val maxDeviation = validBlobAreas.maxOf { abs(it - avgArea) / avgArea.coerceAtLeast(1f) }
        val uniformityScore = (1f - maxDeviation * 0.45f).coerceIn(0.45f, 1f)
        val confidence = (0.55f + uniformityScore * 0.40f)
            .coerceAtMost(if (ivoryCoverage >= 0.60f) 0.96f else 0.74f)

        return PipReadResult(count, confidence)
    }
}
