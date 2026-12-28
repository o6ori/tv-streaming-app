package com.nuvio.tv.ui.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.core.graphics.createBitmap
import coil3.size.Size
import coil3.transform.Transformation

/** A black title logo drawn in white: the app's pages are dark. Colourful logos stay as they are. */
internal object LightLogoTransformation : Transformation() {
    override val cacheKey: String = "light-logo"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        if (!isDarkAndGrey(input)) return input
        val out = createBitmap(input.width, input.height)
        val white = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN) }
        Canvas(out).drawBitmap(input, 0f, 0f, white)
        return out
    }

    /** Looks at about 20 by 20 points; see-through ones don't count. */
    fun isDarkAndGrey(bitmap: Bitmap): Boolean {
        val step = maxOf(1, minOf(bitmap.width, bitmap.height) / 20)
        var light = 0.0
        var colourful = 0.0
        var count = 0
        for (x in 0 until bitmap.width step step) for (y in 0 until bitmap.height step step) {
            val pixel = bitmap.getPixel(x, y)
            if (Color.alpha(pixel) <= 50) continue
            val red = Color.red(pixel)
            val green = Color.green(pixel)
            val blue = Color.blue(pixel)
            light += (0.2126 * red + 0.7152 * green + 0.0722 * blue) / 255
            // The brightness and saturation of colorToHSV, without its call into the system for each point.
            val most = maxOf(red, green, blue)
            // Near black a hue means nothing.
            if (most / 255f > .15f) colourful += (most - minOf(red, green, blue)) / most.toFloat()
            count++
        }
        return count > 0 && light / count < .3 && colourful / count < .2
    }
}
