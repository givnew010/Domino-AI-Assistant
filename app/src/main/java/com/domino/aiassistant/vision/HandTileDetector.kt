package com.domino.aiassistant.vision

import android.graphics.Rect
import android.graphics.RectF
import com.domino.aiassistant.engine.DominoTile
import com.domino.aiassistant.engine.TileZone
import kotlin.math.max
import kotlin.math.min

/**
 * Detects player hand tiles along the bottom tray region, handling single tiles
 * as well as side-by-side adjacent tiles in the player's hand.
 */
class HandTileDetector(
    private val orientationDetector: TileOrientationDetector = TileOrientationDetector(),
    private val pipRecognizer: DominoPipRecognizer = DominoPipRecognizer()
) {

    fun detect(frame: ProcessedFrame, handRegionNormalized: RectF): List<DetectedDominoTile> {
        val left = (handRegionNormalized.left * frame.width).toInt().coerceIn(0, frame.width - 1)
        val top = (handRegionNormalized.top * frame.height).toInt().coerceIn(0, frame.height - 1)
        val right = (handRegionNormalized.right * frame.width).toInt().coerceIn(left + 1, frame.width)
        val bottom = (handRegionNormalized.bottom * frame.height).toInt().coerceIn(top + 1, frame.height)
        val roiW = right - left
        val roiH = bottom - top
        if (roiW < 20 || roiH < 20) return emptyList()

        // Build filled ivory foreground mask inside hand ROI
        val rawMask = BooleanArray(roiW * roiH)
        for (dy in 0 until roiH) {
            val y = top + dy
            for (dx in 0 until roiW) {
                if (frame.isIvoryTilePixel(left + dx, y)) {
                    rawMask[dy * roiW + dx] = true
                }
            }
        }
        val closedMask = closeSmallInternalGaps(rawMask, roiW, roiH, radius = 4)

        // Expected single hand tile width is ~6%..12% of screen width
        val minTileW = (frame.width * 0.055f).toInt().coerceAtLeast(16)
        val minTileH = (minTileW * 1.45f).toInt()
        val maxSingleTileW = (frame.width * 0.145f).toInt().coerceAtLeast(minTileW + 6)

        val components = extractConnectedBoxes(closedMask, roiW, roiH, left, top)
            .filter { it.width() >= minTileW && it.height() >= minTileH }

        val candidateBoxes = mutableListOf<Rect>()
        for (box in components) {
            if (box.width() <= maxSingleTileW) {
                candidateBoxes.add(box)
            } else {
                // Split adjacent touching tiles horizontally via vertical seam projection
                candidateBoxes.addAll(splitAdjacentHorizontalHandTiles(frame, box, minTileW, maxSingleTileW))
            }
        }

        val detections = mutableListOf<DetectedDominoTile>()
        candidateBoxes.sortedBy { it.left }.forEachIndexed { index, rect ->
            val orientation = orientationDetector.detectOrientation(frame, rect)
            val pipRead = pipRecognizer.recognizeTile(frame, rect, orientation)
            val tile = DominoTile(pipRead.firstPip, pipRead.secondPip)
            val normBounds = RectF(
                rect.left.toFloat() / frame.width,
                rect.top.toFloat() / frame.height,
                rect.right.toFloat() / frame.width,
                rect.bottom.toFloat() / frame.height
            )
            detections.add(
                DetectedDominoTile(
                    detectionId = "hand_${index}_${tile.id}",
                    tile = tile,
                    zone = TileZone.HAND,
                    orientation = orientation,
                    boundsNormalized = normBounds,
                    leftHalfConfidence = pipRead.firstConfidence,
                    rightHalfConfidence = pipRead.secondConfidence,
                    confidence = pipRead.overallConfidence
                )
            )
        }
        return detections
    }

    private fun splitAdjacentHorizontalHandTiles(
        frame: ProcessedFrame,
        cluster: Rect,
        minTileW: Int,
        maxTileW: Int
    ): List<Rect> {
        val result = mutableListOf<Rect>()
        var cursorX = cluster.left
        val estTileW = ((minTileW + maxTileW) / 2).coerceAtLeast(minTileW)

        while (cursorX + minTileW <= cluster.right) {
            val remaining = cluster.right - cursorX
            if (remaining <= maxTileW) {
                result.add(Rect(cursorX, cluster.top, cluster.right, cluster.bottom))
                break
            }
            val searchStart = (cursorX + minTileW).coerceAtMost(cluster.right - 2)
            val searchEnd = (cursorX + maxTileW).coerceAtMost(cluster.right - minTileW)
            var bestSplitX = (cursorX + estTileW).coerceIn(searchStart, max(searchStart, searchEnd))
            var lowestIvoryCount = Int.MAX_VALUE
            for (x in searchStart..max(searchStart, searchEnd)) {
                var ivoryCount = 0
                for (y in cluster.top until cluster.bottom) {
                    if (frame.isIvoryTilePixel(x, y)) ivoryCount++
                }
                if (ivoryCount < lowestIvoryCount) {
                    lowestIvoryCount = ivoryCount
                    bestSplitX = x
                }
            }
            result.add(Rect(cursorX, cluster.top, bestSplitX, cluster.bottom))
            cursorX = bestSplitX + 1
        }
        return result
    }
}

internal fun closeSmallInternalGaps(
    mask: BooleanArray,
    w: Int,
    h: Int,
    radius: Int
): BooleanArray {
    val horiz = BooleanArray(w * h)
    for (y in 0 until h) {
        val rowOff = y * w
        var run = 0
        for (x in 0 until w) {
            if (mask[rowOff + x]) {
                horiz[rowOff + x] = true
                run = radius
            } else if (run > 0) {
                // Fill short dark gaps (pips / thin divider) if ivory resumes soon
                var closes = false
                val lookEnd = min(w - 1, x + run)
                for (lx in x + 1..lookEnd) {
                    if (mask[rowOff + lx]) {
                        closes = true
                        break
                    }
                }
                if (closes) horiz[rowOff + x] = true
                run--
            }
        }
    }

    val out = BooleanArray(w * h)
    for (x in 0 until w) {
        var run = 0
        for (y in 0 until h) {
            val idx = y * w + x
            if (horiz[idx]) {
                out[idx] = true
                run = radius
            } else if (run > 0) {
                var closes = false
                val lookEnd = min(h - 1, y + run)
                for (ly in y + 1..lookEnd) {
                    if (horiz[ly * w + x]) {
                        closes = true
                        break
                    }
                }
                if (closes) out[idx] = true
                run--
            }
        }
    }
    return out
}

internal fun extractConnectedBoxes(
    mask: BooleanArray,
    w: Int,
    h: Int,
    offsetX: Int,
    offsetY: Int
): List<Rect> {
    val visited = BooleanArray(w * h)
    val queue = IntArray(w * h)
    val boxes = mutableListOf<Rect>()

    for (i in 0 until w * h) {
        if (!mask[i] || visited[i]) continue
        var head = 0
        var tail = 0
        queue[tail++] = i
        visited[i] = true

        var minX = w
        var maxX = 0
        var minY = h
        var maxY = 0
        var count = 0

        while (head < tail) {
            val idx = queue[head++]
            val x = idx % w
            val y = idx / w
            count++
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y

            if (x > 0 && mask[idx - 1] && !visited[idx - 1]) {
                visited[idx - 1] = true
                queue[tail++] = idx - 1
            }
            if (x + 1 < w && mask[idx + 1] && !visited[idx + 1]) {
                visited[idx + 1] = true
                queue[tail++] = idx + 1
            }
            if (y > 0 && mask[idx - w] && !visited[idx - w]) {
                visited[idx - w] = true
                queue[tail++] = idx - w
            }
            if (y + 1 < h && mask[idx + w] && !visited[idx + w]) {
                visited[idx + w] = true
                queue[tail++] = idx + w
            }
        }

        if (count >= 40) {
            boxes.add(
                Rect(
                    offsetX + minX,
                    offsetY + minY,
                    offsetX + maxX + 1,
                    offsetY + maxY + 1
                )
            )
        }
    }
    return boxes
}
