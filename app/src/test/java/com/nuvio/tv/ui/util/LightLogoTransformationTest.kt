package com.nuvio.tv.ui.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import coil3.size.Size
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LightLogoTransformationTest {
    private fun logo(colour: Int) = Bitmap.createBitmap(100, 40, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawRect(20f, 10f, 80f, 30f, Paint().apply { color = colour })
    }

    private fun shown(colour: Int): Pair<Bitmap, Bitmap> = logo(colour).let { it to runBlocking { LightLogoTransformation.transform(it, Size.ORIGINAL) } }

    @Test
    fun `a black logo turns white and stays see-through around it`() {
        for (dark in listOf(Color.BLACK, Color.rgb(40, 40, 42))) {
            val out = shown(dark).second
            assertEquals(Color.WHITE, out.getPixel(50, 20))
            assertEquals(0, Color.alpha(out.getPixel(2, 2)))
        }
    }

    @Test
    fun `light and colourful logos stay`() {
        for (colour in listOf(Color.WHITE, Color.rgb(150, 10, 10), Color.rgb(10, 20, 120))) shown(colour).let { (before, after) -> assertSame(before, after) }
    }
}
