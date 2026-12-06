package com.domino.aiassistant.vision

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min

/**
 * Downsamples and normalizes raw captured frames into an ARGB IntArray pixel buffer
 * so Vision Engine stages operate at consistent speed regardless of device resolution.
 */
data class ProcessedFrame(
    val width: Int,
    val height: Int,
    val originalWidth: Int,
    val originalHeight: Int,
    val pixels: IntArray
) {
    fun luminanceAt(x: Int, y: Int): Int {
        val c = pixels[y * width + x]
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return (r * 30 + g * 59 + b * 11) / 100
    }

    fun isIvoryTilePixel(x: Int, y: Int): Boolean {
        val c = pixels[y * width + x]
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val saturation = if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC.toFloat()
        return maxC >= 185 && minC >= 165 && saturation <= 0.22f
    }

    fun isBlueTablePixel(x: Int, y: Int): Boolean {
        val c = pixels[y * width + x]
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return b >= 100 && b > r + 28 && g >= r
    }

    fun isWoodenRackPixel(x: Int, y: Int): Boolean {
        val c = pixels[y * width + x]
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return r >= 110 && g in 55..170 && b <= 115 && r > b + 35 && r >= g + 15
    }

    fun pixelSaturation(c: Int): Float {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        return if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC.toFloat()
    }

    fun pixelLuminance(c: Int): Int {
        val r = Color.red(c)
        val g = Color.green(c)
        val b = Color.blue(c)
        return (r * 30 + g * 59 + b * 11) / 100
    }
}

class ScreenFrameProcessor(
    private val targetWorkingWidth: Int = 540
) {
    fun prepare(bitmap: Bitmap): ProcessedFrame {
        val origW = bitmap.width
        val origH = bitmap.height
        val scale = if (origW > targetWorkingWidth) {
            targetWorkingWidth.toFloat() / origW.toFloat()
        } else {
            1f
        }
        val workW = (origW * scale).toInt().coerceAtLeast(1)
        val workH = (origH * scale).toInt().coerceAtLeast(1)

        val workingBitmap = if (workW != origW || workH != origH) {
            Bitmap.createScaledBitmap(bitmap, workW, workH, true)
        } else {
            bitmap
        }

        val pixels = IntArray(workW * workH)
        workingBitmap.getPixels(pixels, 0, workW, 0, 0, workW, workH)
        if (workingBitmap !== bitmap) {
            workingBitmap.recycle()
        }

        return ProcessedFrame(
            width = workW,
            height = workH,
            originalWidth = origW,
            originalHeight = origH,
            pixels = pixels
        )
    }
}
