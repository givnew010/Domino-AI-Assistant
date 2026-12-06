package com.domino.aiassistant.capture

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FrameProcessorTest {

    @Test
    fun shouldProcessFrame_respectsMinimumInterval() {
        val processor = FrameProcessor()
        assertTrue(processor.shouldProcessFrame(nowElapsedMs = 1000L, minIntervalMs = 600L))
        assertFalse(processor.shouldProcessFrame(nowElapsedMs = 1300L, minIntervalMs = 600L))
        assertTrue(processor.shouldProcessFrame(nowElapsedMs = 1600L, minIntervalMs = 600L))
    }

    @Test
    fun computeFingerprint_detectsIdenticalVsChangedBitmaps() {
        val frameA = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        val frameASame = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        val frameB = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
            val canvas = Canvas(this)
            val paint = Paint().apply { color = Color.WHITE }
            canvas.drawRect(20f, 20f, 140f, 90f, paint)
            paint.color = Color.BLACK
            canvas.drawRect(20f, 100f, 140f, 150f, paint)
        }

        val hashA = FrameProcessor.computeBitmapFingerprint(frameA)
        val hashASame = FrameProcessor.computeBitmapFingerprint(frameASame)
        val hashB = FrameProcessor.computeBitmapFingerprint(frameB)

        assertEquals(hashA, hashASame)
        assertFalse(FrameProcessor.hasSignificantFrameChange(hashA, hashASame))
        assertTrue(FrameProcessor.hasSignificantFrameChange(hashA, hashB))

        frameA.recycle()
        frameASame.recycle()
        frameB.recycle()
    }
}
