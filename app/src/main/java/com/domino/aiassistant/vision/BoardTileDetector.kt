package com.domino.aiassistant.vision

import android.graphics.Rect
import android.graphics.RectF
import com.domino.aiassistant.engine.DominoTile
import com.domino.aiassistant.engine.TileZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Detects board domino tiles on the playfield, supporting isolated tiles as well as
 * touching/chained horizontal, vertical, and perpendicular double dominoes.
 */
class BoardTileDetector(
    private val orientationDetector: TileOrientationDetector = TileOrientationDetector(),
    private val pipRecognizer: DominoPipRecognizer = DominoPipRecognizer()
) {

    fun detect(frame: ProcessedFrame, boardRegionNormalized: RectF): List<DetectedDominoTile> {
        val left = (boardRegionNormalized.left * frame.width).toInt().coerceIn(0, frame.width - 1)
        val top = (boardRegionNormalized.top * frame.height).toInt().coerceIn(0, frame.height - 1)
        val right = (boardRegionNormalized.right * frame.width).toInt().coerceIn(left + 1, frame.width)
        val bottom = (boardRegionNormalized.bottom * frame.height).toInt().coerceIn(top + 1, frame.height)
        val roiW = right - left
        val roiH = bottom - top
        if (roiW < 24 || roiH < 24) return emptyList()

        // Ivory tile mask + internal gap closing for colored pips & thin dividers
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

        val unitMin = (frame.width * 0.048f).toInt().coerceAtLeast(14)
        val unitMax = (frame.width * 0.095f).toInt().coerceAtLeast(unitMin + 6)
        val components = extractConnectedBoxes(closedMask, roiW, roiH, left, top)
            .filter { it.width() >= unitMin && it.height() >= unitMin }

        if (components.isEmpty()) return emptyList()

        // Estimate unit half-tile size S from isolated single tiles if present, else ~6.6% of frame width
        val isolatedSizes = components.mapNotNull { box ->
            val w = box.width()
            val h = box.height()
            val ratio = max(w, h).toFloat() / min(w, h).coerceAtLeast(1).toFloat()
            val shortSide = min(w, h)
            if (ratio in 1.65f..2.35f && shortSide in unitMin..unitMax) shortSide else null
        }
        val estimatedUnit = if (isolatedSizes.isNotEmpty()) {
            isolatedSizes.sorted()[isolatedSizes.size / 2]
        } else {
            (frame.width * 0.066f).toInt().coerceIn(unitMin, unitMax)
        }

        val tileBoxes = mutableListOf<Rect>()
        for (box in components) {
            val longSide = max(box.width(), box.height())
            val shortSide = min(box.width(), box.height())
            val aspect = longSide.toFloat() / shortSide.coerceAtLeast(1).toFloat()

            if (shortSide <= (estimatedUnit * 1.40f).toInt() && aspect in 1.55f..2.45f) {
                // Clean single tile
                tileBoxes.add(box)
            } else if (longSide >= (estimatedUnit * 1.6f).toInt()) {
                // Multi-tile chain cluster: segment into non-overlapping Sx2S / 2SxS domino tiles
                tileBoxes.addAll(segmentClusterIntoTiles(frame, closedMask, left, top, roiW, roiH, box, estimatedUnit))
            }
        }

        val results = mutableListOf<DetectedDominoTile>()
        tileBoxes.forEachIndexed { idx, rect ->
            val orientation = orientationDetector.detectOrientation(frame, rect)
            val pipRead = pipRecognizer.recognizeTile(frame, rect, orientation)
            val tile = DominoTile(pipRead.firstPip, pipRead.secondPip)
            val normBounds = RectF(
                rect.left.toFloat() / frame.width,
                rect.top.toFloat() / frame.height,
                rect.right.toFloat() / frame.width,
                rect.bottom.toFloat() / frame.height
            )
            results.add(
                DetectedDominoTile(
                    detectionId = "board_${idx}_${tile.id}",
                    tile = tile,
                    zone = TileZone.BOARD,
                    orientation = orientation,
                    boundsNormalized = normBounds,
                    leftHalfConfidence = pipRead.firstConfidence,
                    rightHalfConfidence = pipRead.secondConfidence,
                    confidence = pipRead.overallConfidence
                )
            )
        }
        return results
    }

    private data class CandidateTile(
        val rect: Rect,
        val score: Float
    )

    private fun segmentClusterIntoTiles(
        frame: ProcessedFrame,
        mask: BooleanArray,
        roiLeft: Int,
        roiTop: Int,
        roiW: Int,
        roiH: Int,
        cluster: Rect,
        unit: Int
    ): List<Rect> {
        val tileLong = (unit * 2.0f).toInt()
        val tileShort = unit
        val step = max(2, unit / 6)
        val candidates = mutableListOf<CandidateTile>()

        // Generate scored vertical (unit x 2*unit) and horizontal (2*unit x unit) tile candidates
        for (y in cluster.top..max(cluster.top, cluster.bottom - tileShort) step step) {
            for (x in cluster.left..max(cluster.left, cluster.right - tileShort) step step) {
                // Vertical candidate
                if (x + tileShort <= cluster.right + 4 && y + tileLong <= cluster.bottom + 4) {
                    val r = Rect(
                        x,
                        y,
                        min(cluster.right, x + tileShort),
                        min(cluster.bottom, y + tileLong)
                    )
                    if (r.width() >= (unit * 0.78f).toInt() && r.height() >= (tileLong * 0.78f).toInt()) {
                        val score = scoreTileWindow(frame, mask, roiLeft, roiTop, roiW, roiH, r, vertical = true)
                        if (score > 0.62f) {
                            candidates.add(CandidateTile(r, score))
                        }
                    }
                }
                // Horizontal candidate
                if (x + tileLong <= cluster.right + 4 && y + tileShort <= cluster.bottom + 4) {
                    val r = Rect(
                        x,
                        y,
                        min(cluster.right, x + tileLong),
                        min(cluster.bottom, y + tileShort)
                    )
                    if (r.width() >= (tileLong * 0.78f).toInt() && r.height() >= (unit * 0.78f).toInt()) {
                        val score = scoreTileWindow(frame, mask, roiLeft, roiTop, roiW, roiH, r, vertical = false)
                        if (score > 0.62f) {
                            candidates.add(CandidateTile(r, score))
                        }
                    }
                }
            }
        }

        // Greedy Non-Maximum Suppression keeping high-scoring non-overlapping tiles
        val accepted = mutableListOf<Rect>()
        for (cand in candidates.sortedByDescending { it.score }) {
            val overlapsExisting = accepted.any { existing ->
                val inter = Rect()
                if (!inter.setIntersect(existing, cand.rect)) {
                    false
                } else {
                    val interArea = inter.width() * inter.height()
                    val candArea = (cand.rect.width() * cand.rect.height()).coerceAtLeast(1)
                    interArea.toFloat() / candArea.toFloat() > 0.12f
                }
            }
            if (!overlapsExisting) {
                accepted.add(refineBounds(mask, roiLeft, roiTop, roiW, roiH, cand.rect))
            }
        }
        return accepted
    }

    private fun scoreTileWindow(
        frame: ProcessedFrame,
        mask: BooleanArray,
        roiLeft: Int,
        roiTop: Int,
        roiW: Int,
        roiH: Int,
        rect: Rect,
        vertical: Boolean
    ): Float {
        var insideHits = 0
        var totalSamples = 0
        val step = 2
        for (y in rect.top until rect.bottom step step) {
            val my = y - roiTop
            if (my !in 0 until roiH) continue
            for (x in rect.left until rect.right step step) {
                val mx = x - roiLeft
                if (mx !in 0 until roiW) continue
                totalSamples++
                if (mask[my * roiW + mx]) insideHits++
            }
        }
        if (totalSamples == 0) return 0f
        val coverage = insideHits.toFloat() / totalSamples.toFloat()
        if (coverage < 0.72f) return 0f

        // Measure full-span divider line continuity (not just single pip dots)
        val dividerScore = if (vertical) {
            val midY = rect.centerY().coerceIn(2, frame.height - 3)
            var lineHits = 0
            var cnt = 0
            for (x in (rect.left + 4) until (rect.right - 4)) {
                val mid = min(frame.luminanceAt(x, midY), min(frame.luminanceAt(x, midY - 1), frame.luminanceAt(x, midY + 1)))
                val around = (frame.luminanceAt(x, midY - 4) + frame.luminanceAt(x, midY + 4)) / 2
                if (around - mid >= 25) lineHits++
                cnt++
            }
            if (cnt == 0) 0f else (lineHits.toFloat() / cnt.toFloat()) * 0.30f
        } else {
            val midX = rect.centerX().coerceIn(2, frame.width - 3)
            var lineHits = 0
            var cnt = 0
            for (y in (rect.top + 4) until (rect.bottom - 4)) {
                val mid = min(frame.luminanceAt(midX, y), min(frame.luminanceAt(midX - 1, y), frame.luminanceAt(midX + 1, y)))
                val around = (frame.luminanceAt(midX - 4, y) + frame.luminanceAt(midX + 4, y)) / 2
                if (around - mid >= 25) lineHits++
                cnt++
            }
            if (cnt == 0) 0f else (lineHits.toFloat() / cnt.toFloat()) * 0.30f
        }

        // Measure outer boundary seam / background drop along tile perimeter
        val seamScore = measureOuterSeamScore(frame, rect, vertical) * 0.35f
        val borderContrast = measureBoundaryDrop(mask, roiLeft, roiTop, roiW, roiH, rect) * 0.15f
        return coverage * 0.60f + dividerScore + seamScore + borderContrast
    }

    private fun measureOuterSeamScore(
        frame: ProcessedFrame,
        rect: Rect,
        vertical: Boolean
    ): Float {
        var seamHits = 0
        var total = 0
        if (vertical) {
            val topEdge = (rect.top - 1).coerceIn(0, frame.height - 1)
            val botEdge = rect.bottom.coerceIn(0, frame.height - 1)
            for (x in (rect.left + 2) until (rect.right - 2) step 2) {
                total += 2
                if (!frame.isIvoryTilePixel(x, topEdge)) seamHits++
                if (!frame.isIvoryTilePixel(x, botEdge)) seamHits++
            }
        } else {
            val leftEdge = (rect.left - 1).coerceIn(0, frame.width - 1)
            val rightEdge = rect.right.coerceIn(0, frame.width - 1)
            for (y in (rect.top + 2) until (rect.bottom - 2) step 2) {
                total += 2
                if (!frame.isIvoryTilePixel(leftEdge, y)) seamHits++
                if (!frame.isIvoryTilePixel(rightEdge, y)) seamHits++
            }
        }
        return if (total == 0) 0f else seamHits.toFloat() / total.toFloat()
    }

    private fun measureBoundaryDrop(
        mask: BooleanArray,
        roiLeft: Int,
        roiTop: Int,
        roiW: Int,
        roiH: Int,
        rect: Rect
    ): Float {
        // Count how many corner notches fall outside mask (rounded domino corners)
        val corners = listOf(
            rect.left to rect.top,
            (rect.right - 1) to rect.top,
            rect.left to (rect.bottom - 1),
            (rect.right - 1) to (rect.bottom - 1)
        )
        var nonMaskCorners = 0
        for ((cx, cy) in corners) {
            val mx = cx - roiLeft
            val my = cy - roiTop
            if (mx !in 0 until roiW || my !in 0 until roiH || !mask[my * roiW + mx]) {
                nonMaskCorners++
            }
        }
        return nonMaskCorners / 4f
    }

    private fun refineBounds(
        mask: BooleanArray,
        roiLeft: Int,
        roiTop: Int,
        roiW: Int,
        roiH: Int,
        rect: Rect
    ): Rect {
        // Tightly trim outer non-mask columns/rows up to 3px
        var l = rect.left
        var t = rect.top
        var r = rect.right
        var b = rect.bottom
        repeat(3) {
            if (l + 2 < r && columnMaskFraction(mask, roiLeft, roiTop, roiW, roiH, l, t, b) < 0.25f) l++
            if (r - 2 > l && columnMaskFraction(mask, roiLeft, roiTop, roiW, roiH, r - 1, t, b) < 0.25f) r--
            if (t + 2 < b && rowMaskFraction(mask, roiLeft, roiTop, roiW, roiH, t, l, r) < 0.25f) t++
            if (b - 2 > t && rowMaskFraction(mask, roiLeft, roiTop, roiW, roiH, b - 1, l, r) < 0.25f) b--
        }
        return Rect(l, t, r, b)
    }

    private fun columnMaskFraction(
        mask: BooleanArray,
        roiLeft: Int,
        roiTop: Int,
        roiW: Int,
        roiH: Int,
        x: Int,
        top: Int,
        bottom: Int
    ): Float {
        val mx = x - roiLeft
        if (mx !in 0 until roiW) return 0f
        var hits = 0
        var total = 0
        for (y in top until bottom) {
            val my = y - roiTop
            if (my in 0 until roiH) {
                total++
                if (mask[my * roiW + mx]) hits++
            }
        }
        return if (total == 0) 0f else hits.toFloat() / total
    }

    private fun rowMaskFraction(
        mask: BooleanArray,
        roiLeft: Int,
        roiTop: Int,
        roiW: Int,
        roiH: Int,
        y: Int,
        left: Int,
        right: Int
    ): Float {
        val my = y - roiTop
        if (my !in 0 until roiH) return 0f
        var hits = 0
        var total = 0
        for (x in left until right) {
            val mx = x - roiLeft
            if (mx in 0 until roiW) {
                total++
                if (mask[my * roiW + mx]) hits++
            }
        }
        return if (total == 0) 0f else hits.toFloat() / total
    }
}
