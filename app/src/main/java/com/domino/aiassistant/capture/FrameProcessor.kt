package com.domino.aiassistant.capture

import android.graphics.Bitmap
import android.media.Image
import android.os.SystemClock
import kotlin.math.abs

/**
 * Processes ImageReader frames into recycled Bitmaps, throttles cadence,
 * and skips unchanged frames to preserve battery and CPU during WePlay play.
 */
class FrameProcessor {

    private var lastAnalyzedElapsedMs: Long = 0L
    private var previousFingerprint: Long? = null
    private var totalProcessedFrames: Long = 0L
    private var skippedUnchangedFrames: Long = 0L

    fun shouldProcessFrame(
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        minIntervalMs: Long
    ): Boolean {
        if (lastAnalyzedElapsedMs == 0L || (nowElapsedMs - lastAnalyzedElapsedMs) >= minIntervalMs) {
            lastAnalyzedElapsedMs = nowElapsedMs
            return true
        }
        return false
    }

    fun processImage(
        image: Image,
        minIntervalMs: Long,
        onChangedBitmap: ((Bitmap) -> Unit)? = null
    ): FrameTelemetry? {
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!shouldProcessFrame(nowElapsed, minIntervalMs)) {
            return null
        }

        val startNs = System.nanoTime()
        val bitmap = imageToBitmap(image) ?: return null
        return try {
            val fingerprint = computeBitmapFingerprint(bitmap)
            val changed = hasSignificantFrameChange(previousFingerprint, fingerprint)
            if (changed) {
                previousFingerprint = fingerprint
                totalProcessedFrames++
                onChangedBitmap?.invoke(bitmap)
            } else {
                skippedUnchangedFrames++
            }
            val durationMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            FrameTelemetry(
                frameCount = totalProcessedFrames,
                skippedUnchangedCount = skippedUnchangedFrames,
                frameWidth = bitmap.width,
                frameHeight = bitmap.height,
                lastFrameTimestampMs = System.currentTimeMillis(),
                lastProcessingDurationMs = durationMs,
                lastFrameChanged = changed
            )
        } finally {
            bitmap.recycle()
        }
    }

    fun reset() {
        lastAnalyzedElapsedMs = 0L
        previousFingerprint = null
        totalProcessedFrames = 0L
        skippedUnchangedFrames = 0L
    }

    companion object {
        /**
         * Safely converts an RGBA_8888 Image from ImageReader to a tightly-packed ARGB_8888 Bitmap,
         * removing any rowStride padding.
         */
        fun imageToBitmap(image: Image): Bitmap? {
            val width = image.width
            val height = image.height
            if (width <= 0 || height <= 0) return null

            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer ?: return null
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            if (pixelStride <= 0) return null

            val rowPadding = rowStride - pixelStride * width
            val paddedWidth = width + rowPadding / pixelStride

            val paddedBitmap = Bitmap.createBitmap(
                paddedWidth,
                height,
                Bitmap.Config.ARGB_8888
            )
            buffer.rewind()
            paddedBitmap.copyPixelsFromBuffer(buffer)

            return if (paddedWidth == width) {
                paddedBitmap
            } else {
                val cropped = Bitmap.createBitmap(paddedBitmap, 0, 0, width, height)
                paddedBitmap.recycle()
                cropped
            }
        }

        /**
         * Computes a lightweight 64-bit perceptual grid hash over 8x8 samples
         * to detect whether visual game state changed between frames.
         */
        fun computeBitmapFingerprint(bitmap: Bitmap): Long {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return 0L

            var hash = 0L
            var bitIndex = 0
            var prevLuma = 0

            for (row in 0 until 8) {
                val y = ((row + 0.5f) * h / 8f).toInt().coerceIn(0, h - 1)
                for (col in 0 until 8) {
                    val x = ((col + 0.5f) * w / 8f).toInt().coerceIn(0, w - 1)
                    val pixel = bitmap.getPixel(x, y)
                    val r = (pixel shr 16) and 0xFF
                    val g = (pixel shr 8) and 0xFF
                    val b = pixel and 0xFF
                    val luma = (r * 30 + g * 59 + b * 11) / 100
                    if (bitIndex > 0 && abs(luma - prevLuma) >= 6 && luma > prevLuma) {
                        hash = hash or (1L shl bitIndex)
                    }
                    prevLuma = luma
                    bitIndex++
                }
            }
            return hash
        }

        fun hasSignificantFrameChange(previousHash: Long?, newHash: Long, minBitDiff: Int = 2): Boolean {
            if (previousHash == null) return true
            return java.lang.Long.bitCount(previousHash xor newHash) >= minBitDiff
        }
    }
}
