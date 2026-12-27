package com.nuvio.tv.smoke

import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A step along a row has to be drawn sixty times a second on a small stick, so nothing big may be built on the way. */
@RunWith(RobolectricTestRunner::class)
class RowStepTest : AppWalk() {
    private fun built(name: String) = Rebuilds.counts().filterKeys { it.substringAfterLast('.') == name }.values.sum()

    @Test
    fun theNextTitlesWordsAreThereBeforeThePress() = walk({ PretendAddon((1..6).map { "row$it" to "Row $it" }) }) { app ->
        app.press(KEYCODE_DPAD_DOWN, 40)
        app.onActivity { Causes.install() }
        val late = mutableListOf<String>()
        listOf(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_LEFT, KEYCODE_DPAD_DOWN).forEachIndexed { step, key ->
            Causes.start()
            app.press(key, 0, steps = GLIDE_STEPS)
            File("build/pictures/causes-$step.txt").writeText(Causes.stop())
            app.picture("step$step-arrived")
            // The title in another row comes with its name; only those beside the chosen one have their words ready.
            val names = if (key == KEYCODE_DPAD_DOWN) 1 else 0
            listOf("HeroTitleContent" to 0, "FrameTitle" to names, "ModernHomeContent" to 0).forEach { (part, most) ->
                if (built(part) > most) late += "press ${step + 1} built ${built(part)} $part"
            }
            // Along a row at most the poster that comes into reach is new; a new row brings its own.
            if (key != KEYCODE_DPAD_DOWN && built("ModernCarouselCard") > 1) {
                late += "press ${step + 1} built ${built("ModernCarouselCard")} posters"
            }
            app.settle(30)
            app.picture("step$step-rested")
        }
        app.onActivity { Causes.remove() }
        assertEquals("", late.joinToString("\n"))
    }

    private companion object {
        /** Steps of 50 ms: up to just before the row has come to rest. */
        const val GLIDE_STEPS = 5
    }
}
