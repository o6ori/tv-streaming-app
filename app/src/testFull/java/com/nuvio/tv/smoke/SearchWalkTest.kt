package com.nuvio.tv.smoke

import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import com.nuvio.tv.launcher.AppIconDefault
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The search page with the remote: letters, posters, and back. */
@RunWith(RobolectricTestRunner::class)
class SearchWalkTest : AppWalk() {
    private fun ActivityScenario<AppIconDefault>.openSearch() {
        press(KeyEvent.KEYCODE_DPAD_UP, 6)
        press(KeyEvent.KEYCODE_DPAD_LEFT, 4)
        press(KeyEvent.KEYCODE_DPAD_CENTER, 60)
    }

    @Test
    fun lettersFindTitlesAndPostersOpenThem() {
        val addon = PretendAddon()
        walk({ addon }) { app ->
            app.openSearch()
            app.picture("q1-explore")
            // From A: one down is G, then right to H, and OK types it.
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 4)
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 2)
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 4)
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
            app.picture("q2-gh")
            assertTrue(addon.asked.toString(), addon.asked.any { "search=Gh" in it })
            repeat(5) { app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 4) }
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 10)
            app.picture("q3-posters")
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
            app.picture("q4-title")
            app.press(KeyEvent.KEYCODE_BACK, 40)
            app.picture("q5-back-on-the-poster")
            app.press(KeyEvent.KEYCODE_BACK, 10)
            app.picture("q6-back-on-the-letters")
            // A real keyboard types straight in.
            app.press(KeyEvent.KEYCODE_X, 40)
            app.picture("q7-keyboard")
            assertTrue(addon.asked.toString(), addon.asked.any { "search=Ghx" in it })
            app.press(KeyEvent.KEYCODE_DPAD_UP, 6)
            app.press(KeyEvent.KEYCODE_DPAD_UP, 6)
            app.picture("q8-phone-button")
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
            app.pictureOfPopUp("q9-phone")
        }
    }

    @Test
    fun recentSearchesStandUnderTheLetters() = walk { app ->
        app.openSearch()
        app.press(KeyEvent.KEYCODE_S, 2)
        app.press(KeyEvent.KEYCODE_I, 40)
        repeat(6) { app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 3) }
        app.press(KeyEvent.KEYCODE_BACK, 10)
        repeat(6) { app.press(KeyEvent.KEYCODE_DPAD_DOWN, 3) }
        app.press(KeyEvent.KEYCODE_DPAD_DOWN, 6)
        app.picture("r1-recent")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 60)
        app.picture("r2-picked")
        app.press(KeyEvent.KEYCODE_BACK, 10)
        repeat(3) { app.press(KeyEvent.KEYCODE_DPAD_DOWN, 3) }
        app.picture("r3-letters")
    }
}
