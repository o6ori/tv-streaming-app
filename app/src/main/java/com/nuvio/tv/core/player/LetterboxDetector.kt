package com.nuvio.tv.core.player

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs

object LetterboxDetector {

    const val SAMPLE_INTERVAL_MS = 250L
    private const val SAMPLE_WINDOW_FRACTION = 0.2f

    const val SAMPLE_WIDTH = 64
    const val SAMPLE_HEIGHT = 120

    private const val DARK_LUMA = 40
    private const val BRIGHT_PIXEL_TOLERANCE = 0.03f
    private const val MIN_BAR_FRACTION = 0.03f
    private const val MAX_BAR_FRACTION = 0.2f
    private const val EDGE_PADDING = 0.01f

    /** Bars at the sides only count where an old 4:3 picture has them; a dark set often leaves the edges dark. */
    private val SIDE_BARS = 0.105f..0.145f

    fun detectBar(pixels: IntArray, width: Int, height: Int): Float? {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return null
        val top = (0 until height).firstOrNull { !isDarkRow(pixels, width, it) } ?: return null
        val bottom = (height - 1 downTo 0).first { !isDarkRow(pixels, width, it) }
        val bar = minOf(top, height - 1 - bottom).toFloat() / height
        return when {
            bar > MAX_BAR_FRACTION -> null
            bar < MIN_BAR_FRACTION -> sideBar(pixels, width, height)
            else -> bar + EDGE_PADDING
        }
    }

    private fun sideBar(pixels: IntArray, width: Int, height: Int): Float {
        val left = (0 until width).firstOrNull { !isDarkColumn(pixels, width, height, it) } ?: return 0f
        val right = (width - 1 downTo 0).first { !isDarkColumn(pixels, width, height, it) }
        val bar = minOf(left, width - 1 - right).toFloat() / width
        return if (bar in SIDE_BARS) bar + EDGE_PADDING else 0f
    }

    fun isSampleWindowOver(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && positionMs >= durationMs * SAMPLE_WINDOW_FRACTION

    fun zoomFor(bar: Float): Float = if (bar <= 0f) 1f else 1f / (1f - 2f * bar)

    private fun isDarkRow(pixels: IntArray, width: Int, row: Int): Boolean = isDark(width) { pixels[row * width + it] }

    private fun isDarkColumn(pixels: IntArray, width: Int, height: Int, column: Int): Boolean =
        isDark(height) { pixels[it * width + column] }

    private inline fun isDark(count: Int, pixel: (Int) -> Int): Boolean {
        val allowedBright = (count * BRIGHT_PIXEL_TOLERANCE).toInt()
        var bright = 0
        for (i in 0 until count) {
            if (luma(pixel(i)) > DARK_LUMA && ++bright > allowedBright) return false
        }
        return true
    }

    private fun luma(color: Int): Int {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }
}

class LetterboxSampler {

    private val bitmap = Bitmap.createBitmap(
        LetterboxDetector.SAMPLE_WIDTH,
        LetterboxDetector.SAMPLE_HEIGHT,
        Bitmap.Config.ARGB_8888
    )
    private val pixels = IntArray(LetterboxDetector.SAMPLE_WIDTH * LetterboxDetector.SAMPLE_HEIGHT)

    fun sample(textureView: TextureView): Float? {
        if (!textureView.isAvailable) return null
        textureView.getBitmap(bitmap)
        return detect()
    }

    /** A video plane cannot be read like a texture: one copy of its current frame is taken instead, only where [PlaneCopyGuard] allows one. */
    suspend fun sample(surfaceView: SurfaceView): Float? {
        if (!PlaneCopyGuard.allowed()) return null
        val surface = surfaceView.holder.surface
        if (released || copying || surface == null || !surface.isValid) return null
        val copied = suspendCancellableCoroutine<Boolean> { continuation ->
            copying = true
            runCatching {
                PixelCopy.request(surfaceView, bitmap, { result ->
                    copying = false
                    if (released) bitmap.recycle()
                    if (continuation.isActive) continuation.resume(result == PixelCopy.SUCCESS)
                }, Handler(Looper.getMainLooper()))
            }.onFailure {
                copying = false
                if (continuation.isActive) continuation.resume(false)
            }
        }
        return if (copied && !released) detect() else null
    }

    private fun detect(): Float? {
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return LetterboxDetector.detectBar(pixels, bitmap.width, bitmap.height)
    }

    private var copying = false
    private var released = false

    /** A copy still on its way keeps the bitmap until it lands. */
    fun release() {
        released = true
        if (!copying) bitmap.recycle()
    }
}

class LetterboxTracker {

    private var streakBar: Float? = null
    private var streak = 0

    fun onSample(bar: Float): Float? {
        val current = streakBar
        val stableBar = if (current != null && abs(bar - current) <= STABLE_TOLERANCE) {
            streak++
            minOf(current, bar)
        } else {
            streak = 1
            bar
        }
        streakBar = stableBar
        val enough = if (stableBar > 0f) STABLE_SAMPLES else NO_BARS_SAMPLES
        if (streak < enough) return null
        return LetterboxDetector.zoomFor(stableBar)
    }

    private companion object {
        const val STABLE_SAMPLES = 4
        /** Ten seconds: a studio's logo often fills the picture before a film with bars begins. */
        const val NO_BARS_SAMPLES = (10_000 / LetterboxDetector.SAMPLE_INTERVAL_MS).toInt()
        const val STABLE_TOLERANCE = 0.015f
    }
}
