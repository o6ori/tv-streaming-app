package com.nuvio.tv.core.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Scale
import java.net.URLDecoder
import java.net.URLEncoder

/** The picture of a streaming service: a scene of what is popular there under its colour, and on the narrow card its name. No logos. */
object ServiceCardArt {
    private const val SCHEME = "nuvio-service-art"
    private const val CARD = "card"
    private const val WIDE = "wide"
    private const val CARD_WIDTH = 400
    private const val CARD_HEIGHT = 600
    private const val WIDE_WIDTH = 960
    private const val WIDE_HEIGHT = 540
    private const val MARGIN = .1f

    fun card(name: String, colour: Int, scene: String? = null): String = "$SCHEME://$CARD/$colour/" + URLEncoder.encode(name, "UTF-8") + part(scene)

    /** For the wide frame, which writes the name itself. */
    fun wide(colour: Int, scene: String? = null): String = "$SCHEME://$WIDE/$colour/-" + part(scene)

    private fun part(scene: String?) = scene?.let { "/" + URLEncoder.encode(it, "UTF-8") }.orEmpty()

    internal fun sceneOf(url: String): String? =
        url.removePrefix("$SCHEME://").split('/').getOrNull(3)?.let { URLDecoder.decode(it, "UTF-8") }?.takeIf { it.startsWith("https://") }

    internal fun draw(url: String, scene: Bitmap? = null): Bitmap? {
        val parts = url.removePrefix("$SCHEME://").split('/')
        val colour = parts.getOrNull(1)?.toIntOrNull() ?: return null
        return when (parts[0]) {
            CARD -> ground(CARD_WIDTH, CARD_HEIGHT, colour, scene).also { name(it, URLDecoder.decode(parts.getOrElse(2) { "" }, "UTF-8")) }
            WIDE -> ground(WIDE_WIDTH, WIDE_HEIGHT, colour, scene)
            else -> null
        }
    }

    private fun ground(width: Int, height: Int, colour: Int, scene: Bitmap?): Bitmap {
        val out = createBitmap(width, height)
        val canvas = Canvas(out)
        val w = width.toFloat()
        val h = height.toFloat()
        val paint = Paint(Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (scene != null) {
            // The middle of the scene fills the card; the service's colour rises from the bottom, where the name is.
            val scale = maxOf(w / scene.width, h / scene.height)
            val across = (w / scale).toInt().coerceAtMost(scene.width)
            val down = (h / scale).toInt().coerceAtMost(scene.height)
            val left = (scene.width - across) / 2
            val top = (scene.height - down) / 2
            canvas.drawBitmap(scene, Rect(left, top, left + across, top + down), RectF(0f, 0f, w, h), paint)
            val deep = shade(colour, .55f)
            paint.shader = LinearGradient(0f, h * .3f, 0f, h, deep and 0xFFFFFF, deep, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)
            return out
        }
        paint.shader = LinearGradient(0f, 0f, w, h, colour, shade(colour, .22f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = RadialGradient(w * .85f, h * .1f, maxOf(w, h) * .7f, Color.argb(70, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        return out
    }

    /** One word a line, as large as the longest allows. */
    private fun name(card: Bitmap, name: String) {
        val words = name.split(' ').filter(String::isNotBlank)
        if (words.isEmpty()) return
        val room = card.width * (1 - 2 * MARGIN)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 100f
        }
        paint.textSize = (100f * room / words.maxOf(paint::measureText)).coerceAtMost(card.width * .24f)
        val line = paint.textSize * 1.1f
        val canvas = Canvas(card)
        words.forEachIndexed { index, word ->
            canvas.drawText(word, card.width * MARGIN, card.height * .92f - line * (words.lastIndex - index), paint)
        }
    }

    private fun shade(colour: Int, share: Float): Int = Color.rgb(
        (Color.red(colour) * share).toInt(), (Color.green(colour) * share).toInt(), (Color.blue(colour) * share).toInt()
    )

    class Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? =
            if (data.scheme != SCHEME) null else object : Fetcher {
                override suspend fun fetch(): FetchResult? {
                    val url = data.toString()
                    return draw(url, sceneOf(url)?.let { scene(it) })?.let { ImageFetchResult(it.asImage(), isSampled = false, dataSource = DataSource.MEMORY) }
                }

                /** Null when it can't be had, and the card is plain. */
                private suspend fun scene(url: String): Bitmap? {
                    val request = ImageRequest.Builder(options.context).data(url).size(WIDE_WIDTH, CARD_HEIGHT).scale(Scale.FILL)
                        .memoryCachePolicy(CachePolicy.DISABLED).allowHardware(false).build()
                    return ((imageLoader.execute(request) as? SuccessResult)?.image as? BitmapImage)?.bitmap
                }
            }
    }
}
