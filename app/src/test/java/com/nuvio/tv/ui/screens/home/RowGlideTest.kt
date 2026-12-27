package com.nuvio.tv.ui.screens.home

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Compose starts a row's scroll curve anew at every frame, from wherever the row is: a curve must give the same way then too. */
class RowGlideTest {
    private val step = 370f
    private val frameMs = 1000f / 60

    /** What is left to slide after each picture, asked the way Compose's own scrolling asks. */
    private fun slide(from: Float, gapsMs: Sequence<Float> = generateSequence { frameMs }): List<Float> {
        val spec = RowGlideSpec(step, ROW_GLIDE_MS).vectorize(Float.VectorConverter)
        val seen = mutableListOf(from)
        for (gap in gapsMs) {
            val next = spec.getValueFromNanos((gap * 1_000_000).toLong(), AnimationVector1D(seen.last()), AnimationVector1D(0f), AnimationVector1D(0f)).value
            seen += next
            if (next == 0f || seen.size > 200) break
        }
        return seen
    }

    @Test
    fun `a step takes the glide's time and then ends, without a crawl`() {
        val pictures = slide(step).size - 1

        assertEquals(ROW_GLIDE_MS / frameMs, pictures.toFloat(), 1.5f)
    }

    @Test
    fun `no picture jumps far, and each moves a little less than the one before`() {
        val moves = slide(step).zipWithNext { a, b -> a - b }

        assertTrue("first picture moves ${moves.first()}", moves.first() < step * 0.15f)
        moves.zipWithNext { a, b -> assertTrue("$a then $b", b <= a + 0.01f) }
    }

    @Test
    fun `a late picture catches up to where the row would have been`() {
        val even = slide(step)
        val late = slide(step, sequenceOf(frameMs, frameMs * 2) + generateSequence { frameMs })

        assertEquals(even[3], late[2], 0.5f)
        assertEquals(even[5], late[4], 0.5f)
    }

    @Test
    fun `it goes the other way alike`() {
        assertEquals(slide(step), slide(-step).map { kotlin.math.abs(it) })
    }

    @Test
    fun `with several steps to go it hurries, so a held key never leaves the row far behind`() {
        assertTrue(slide(step * 3).size - 1 <= 2.2f * ROW_GLIDE_MS / frameMs)
    }

    @Test
    fun `the row moves in the first picture after a press`() {
        val spec = RowGlideSpec(step, ROW_GLIDE_MS).vectorize(Float.VectorConverter)
        val first = spec.getValueFromNanos(0, AnimationVector1D(step), AnimationVector1D(0f), AnimationVector1D(0f)).value

        assertEquals(slide(step)[1], first, 0.5f)
    }
}
