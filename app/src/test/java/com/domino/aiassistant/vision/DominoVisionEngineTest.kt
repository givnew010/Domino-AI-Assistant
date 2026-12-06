package com.domino.aiassistant.vision

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.domino.aiassistant.engine.DominoTile
import com.domino.aiassistant.engine.TileZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DominoVisionEngineTest {

    private val extractor = GameStateExtractor()
    private val pipRecognizer = DominoPipRecognizer()
    private val orientationDetector = TileOrientationDetector()
    private val frameProcessor = ScreenFrameProcessor()

    @Test
    fun pipRecognizer_readsAllZeroToSix_forVerticalAndHorizontalTiles() {
        val pairs = listOf(
            0 to 0, 0 to 3, 1 to 2, 2 to 5, 3 to 4, 4 to 6, 5 to 6, 6 to 6
        )

        var correctReads = 0
        val totalHalves = pairs.size * 2 * 2 // vertical + horizontal

        for ((a, b) in pairs) {
            // Vertical 100x200 tile on blue background
            val vBmp = renderSyntheticTable(
                width = 300,
                height = 360,
                tiles = listOf(SyntheticTileSpec(100, 80, 100, 200, a, b, vertical = true))
            )
            val vFrame = frameProcessor.prepare(vBmp)
            val vRect = Rect(100, 80, 200, 280)
            assertEquals(TileOrientation.VERTICAL, orientationDetector.detectOrientation(vFrame, vRect))
            val vRes = pipRecognizer.recognizeTile(vFrame, vRect, TileOrientation.VERTICAL)
            if (vRes.firstPip == a) correctReads++
            if (vRes.secondPip == b) correctReads++
            vBmp.recycle()

            // Horizontal 200x100 tile
            val hBmp = renderSyntheticTable(
                width = 360,
                height = 300,
                tiles = listOf(SyntheticTileSpec(80, 100, 200, 100, a, b, vertical = false))
            )
            val hFrame = frameProcessor.prepare(hBmp)
            val hRect = Rect(80, 100, 280, 200)
            assertEquals(TileOrientation.HORIZONTAL, orientationDetector.detectOrientation(hFrame, hRect))
            val hRes = pipRecognizer.recognizeTile(hFrame, hRect, TileOrientation.HORIZONTAL)
            if (hRes.firstPip == a) correctReads++
            if (hRes.secondPip == b) correctReads++
            hBmp.recycle()
        }

        val accuracy = correctReads.toFloat() / totalHalves.toFloat()
        assertEquals("Expected 100% half-tile accuracy across 0..6", 1.0f, accuracy, 0.001f)
    }

    @Test
    fun gameStateExtractor_separatesHandAndBoard_readsAdjacentTiles_andFindsOpenEnds() {
        val w = 540
        val h = 1200
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        // Blue WePlay-like table in middle
        fillRect(bmp, 0, 0, w, (h * 0.76f).toInt(), Color.rgb(18, 102, 168))

        // Warm wooden tray at bottom
        fillRect(bmp, 0, (h * 0.78f).toInt(), w, (h * 0.94f).toInt(), Color.rgb(168, 98, 42))

        // Draw connected 3-tile chain on board: [2|5] -- [5|3] -- [3|1]
        // Unit half-tile = 34px -> horizontal tile 68x34
        drawDominoOnBitmap(bmp, 120f, 480f, 68f, 34f, 2, 5, vertical = false)
        drawDominoOnBitmap(bmp, 190f, 480f, 68f, 34f, 5, 3, vertical = false)
        drawDominoOnBitmap(bmp, 260f, 480f, 68f, 34f, 3, 1, vertical = false)

        // Draw two adjacent vertical hand tiles on wooden rack: [0|4] and [6|2]
        drawDominoOnBitmap(bmp, 180f, 920f, 48f, 96f, 0, 4, vertical = true)
        drawDominoOnBitmap(bmp, 232f, 920f, 48f, 96f, 6, 2, vertical = true)

        val state = extractor.extract(bmp, confidenceThreshold = 0.70f)
        bmp.recycle()

        assertTrue(state.isGameScreen)
        assertEquals(2, state.handTiles.size)
        assertEquals(3, state.boardTiles.size)
        assertTrue(state.handTiles.all { it.zone == TileZone.HAND })
        assertTrue(state.boardTiles.all { it.zone == TileZone.BOARD })

        val handIds = state.handTiles.map { it.tile.id }.toSet()
        assertTrue(handIds.contains("0|4"))
        assertTrue(handIds.contains("2|6"))

        val diag = state.boardTiles.joinToString { "${it.tile.left}|${it.tile.right}[${it.boundsNormalized.left}..${it.boundsNormalized.right}]" }
        assertEquals("boardTiles=$diag, inconsistency=${state.inconsistencyReason}", 2, state.leftOpenEnd)
        assertEquals("boardTiles=$diag", 1, state.rightOpenEnd)
        assertFalse(state.hasInconsistency)
    }

    @Test
    fun manualCorrection_clearsDuplicateInconsistencyAndLowConfidenceWarning() {
        val lowTile = DetectedDominoTile(
            detectionId = "hand_0_3|5",
            tile = DominoTile(3, 5),
            zone = TileZone.HAND,
            orientation = TileOrientation.VERTICAL,
            boundsNormalized = RectF(0.4f, 0.75f, 0.5f, 0.88f),
            leftHalfConfidence = 0.50f,
            rightHalfConfidence = 0.60f,
            confidence = 0.50f
        )
        val boardTile = DetectedDominoTile(
            detectionId = "board_0_3|5",
            tile = DominoTile(3, 5),
            zone = TileZone.BOARD,
            orientation = TileOrientation.HORIZONTAL,
            boundsNormalized = RectF(0.3f, 0.4f, 0.45f, 0.46f),
            leftHalfConfidence = 0.92f,
            rightHalfConfidence = 0.94f,
            confidence = 0.92f
        )

        val initial = ExtractedVisionState(
            isGameScreen = true,
            screenConfidence = 0.90f,
            handTiles = listOf(lowTile),
            boardTiles = listOf(boardTile),
            lowConfidenceTiles = listOf(lowTile),
            trustedHandTiles = emptyList(),
            trustedBoardTiles = listOf(boardTile.tile),
            leftOpenEnd = 3,
            rightOpenEnd = 5,
            confidenceThresholdUsed = 0.75f
        )

        assertTrue(initial.requiresManualReview)
        assertTrue(initial.trustedHandTiles.isEmpty())

        // User corrects low-confidence tile from 3|5 to 0|3
        val corrected = extractor.applyManualCorrection(
            initial,
            ManualTileCorrection(
                detectionId = "hand_0_3|5",
                newLeftPip = 0,
                newRightPip = 3
            )
        )

        assertFalse(corrected.requiresManualReview)
        assertEquals(1, corrected.trustedHandTiles.size)
        assertEquals("0|3", corrected.trustedHandTiles.first().id)
        assertTrue(corrected.handTiles.first().isManuallyCorrected)
    }

    @Test
    fun realWePlayScreenshot_detectsGameScreenAndPlayerHandTile() {
        val screenshotFile = listOf(
            File("public/assets/aistudio/Screenshot_____-__-__-__-__-__-____com.wejoy.weplay.ar_0ba6aeb2.jpg"),
            File("../public/assets/aistudio/Screenshot_____-__-__-__-__-__-____com.wejoy.weplay.ar_0ba6aeb2.jpg")
        ).firstOrNull { it.exists() }

        assertNotNull("Attached WePlay screenshot should exist in workspace", screenshotFile)
        val bitmap = BitmapFactory.decodeFile(screenshotFile!!.absolutePath)
        assertNotNull("WePlay screenshot bitmap should decode cleanly", bitmap)

        val state = extractor.extract(bitmap, confidenceThreshold = 0.70f)
        bitmap.recycle()

        assertTrue("Should detect WePlay Domino screen", state.isGameScreen)
        assertTrue("Should detect player hand tile(s)", state.handTiles.isNotEmpty())
        assertTrue(
            "Player hand in screenshot contains 0|3",
            state.handTiles.any { it.tile.id == "0|3" }
        )
        assertTrue("Should detect multiple board tiles on WePlay table", state.boardTiles.size >= 8)
    }

    private data class SyntheticTileSpec(
        val x: Int,
        val y: Int,
        val w: Int,
        val h: Int,
        val a: Int,
        val b: Int,
        val vertical: Boolean
    )

    private fun renderSyntheticTable(
        width: Int,
        height: Int,
        tiles: List<SyntheticTileSpec>
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(15, 95, 160))
        tiles.forEach { t ->
            drawDominoOnBitmap(
                bmp,
                t.x.toFloat(),
                t.y.toFloat(),
                t.w.toFloat(),
                t.h.toFloat(),
                t.a,
                t.b,
                t.vertical
            )
        }
        return bmp
    }

    private fun drawDominoOnBitmap(
        bmp: Bitmap,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        firstPip: Int,
        secondPip: Int,
        vertical: Boolean
    ) {
        val xi = x.toInt()
        val yi = y.toInt()
        val wi = w.toInt()
        val hi = h.toInt()

        fillRect(bmp, xi, yi, xi + wi, yi + hi, Color.rgb(248, 248, 244))

        val dividerColor = Color.rgb(140, 150, 165)
        if (vertical) {
            val midY = yi + hi / 2
            fillRect(bmp, xi + (wi * 0.14f).toInt(), midY - 1, xi + (wi * 0.86f).toInt(), midY + 1, dividerColor)
            drawPipsPixels(bmp, firstPip, xi, yi, wi, hi / 2)
            drawPipsPixels(bmp, secondPip, xi, midY, wi, hi / 2)
        } else {
            val midX = xi + wi / 2
            fillRect(bmp, midX - 1, yi + (hi * 0.14f).toInt(), midX + 1, yi + (hi * 0.86f).toInt(), dividerColor)
            drawPipsPixels(bmp, firstPip, xi, yi, wi / 2, hi)
            drawPipsPixels(bmp, secondPip, midX, yi, wi / 2, hi)
        }
    }

    private fun drawPipsPixels(
        bmp: Bitmap,
        count: Int,
        ox: Int,
        oy: Int,
        hw: Int,
        hh: Int
    ) {
        if (count <= 0) return
        val pipColor = when (count) {
            1 -> Color.rgb(225, 29, 72)
            2 -> Color.rgb(249, 115, 22)
            3 -> Color.rgb(14, 165, 233)
            4 -> Color.rgb(245, 158, 11)
            5 -> Color.rgb(16, 185, 129)
            else -> Color.rgb(139, 92, 246)
        }
        val r = (minOf(hw, hh) * 0.095f).coerceAtLeast(2.5f)
        val l = ox + hw * 0.27f
        val cx = ox + hw * 0.50f
        val rt = ox + hw * 0.73f
        val t = oy + hh * 0.27f
        val cy = oy + hh * 0.50f
        val b = oy + hh * 0.73f

        val pts = when (count) {
            1 -> listOf(cx to cy)
            2 -> listOf(l to t, rt to b)
            3 -> listOf(l to t, cx to cy, rt to b)
            4 -> listOf(l to t, rt to t, l to b, rt to b)
            5 -> listOf(l to t, rt to t, cx to cy, l to b, rt to b)
            else -> listOf(l to t, rt to t, l to cy, rt to cy, l to b, rt to b)
        }
        pts.forEach { (px, py) -> fillCircle(bmp, px, py, r, pipColor) }
    }

    private fun fillRect(bmp: Bitmap, left: Int, top: Int, right: Int, bottom: Int, color: Int) {
        val l = left.coerceIn(0, bmp.width)
        val t = top.coerceIn(0, bmp.height)
        val r = right.coerceIn(l, bmp.width)
        val b = bottom.coerceIn(t, bmp.height)
        for (py in t until b) {
            for (px in l until r) {
                bmp.setPixel(px, py, color)
            }
        }
    }

    private fun fillCircle(bmp: Bitmap, cx: Float, cy: Float, radius: Float, color: Int) {
        val r2 = radius * radius
        val l = (cx - radius).toInt().coerceIn(0, bmp.width - 1)
        val r = (cx + radius).toInt().coerceIn(0, bmp.width - 1)
        val t = (cy - radius).toInt().coerceIn(0, bmp.height - 1)
        val b = (cy + radius).toInt().coerceIn(0, bmp.height - 1)
        for (py in t..b) {
            for (px in l..r) {
                val dx = px - cx
                val dy = py - cy
                if (dx * dx + dy * dy <= r2) {
                    bmp.setPixel(px, py, color)
                }
            }
        }
    }
}
