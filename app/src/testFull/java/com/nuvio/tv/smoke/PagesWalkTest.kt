package com.nuvio.tv.smoke

import android.view.KeyEvent
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Home, Shows and Movies with the add-on a new installation starts with: each has rows of its own. */
@RunWith(RobolectricTestRunner::class)
class PagesWalkTest : AppWalk() {
    @Test
    fun eachPageHasItsOwnRows() {
        val addon = PretendAddon(starter = true)
        walk({ addon }) { app ->
            app.picture("p1-home")
            repeat(3) { app.press(KeyEvent.KEYCODE_DPAD_DOWN, 24); app.picture("p2-home-${it + 1}") }
            repeat(5) { app.press(KeyEvent.KEYCODE_DPAD_UP, 16) }
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 40)
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
            repeat(7) { app.press(KeyEvent.KEYCODE_DPAD_DOWN, 24); app.picture("p3-shows-${it + 1}") }
            repeat(9) { app.press(KeyEvent.KEYCODE_DPAD_UP, 16) }
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 40)
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
            repeat(7) { app.press(KeyEvent.KEYCODE_DPAD_DOWN, 24); app.picture("p4-movies-${it + 1}") }
            assertTrue(addon.asked.toString(), addon.asked.any { "/movie/top/genre=Horror" in it })
            assertTrue(addon.asked.toString(), addon.asked.any { "/series/top/genre=Crime" in it })
        }
    }
}
