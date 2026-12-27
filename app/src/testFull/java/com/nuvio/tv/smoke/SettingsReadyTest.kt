package com.nuvio.tv.smoke

import android.view.KeyEvent
import com.nuvio.tv.ui.navigation.RemoteIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

/** Settings is built while Home stands still, so opening it only has to show it. */
@RunWith(RobolectricTestRunner::class)
class SettingsReadyTest : AppWalk() {
    private fun built(name: String) = Rebuilds.counts().filterKeys { it.substringAfterLast('.') == name }.values.sum()

    @Test
    fun settingsOpensWithoutBeingBuiltAndIsNewOnEachVisit() {
        RemoteIdle.lastKeyAtMs = 0L
        walk { app ->
            var waited = 0
            while (ShadowLog.getLogsForTag("KeptPages").none { it.msg == "preparing settings" } && waited++ < 300) app.settle(1)
            app.settle(40)
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 6)
            app.press(KeyEvent.KEYCODE_DPAD_UP, 6)
            repeat(6) { app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 2) }
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
            app.picture("set1-settings")
            assertTrue("made ready", waited < 300)
            // The menu entry that takes the remote changes; the page it opens on was there already.
            assertEquals("built by the press", 0, built("ProfileSettingsContent"))
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 10)
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 10)
            app.picture("set2-down")
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 12)
            app.picture("set3-options")
            app.press(KeyEvent.KEYCODE_BACK, 10)
            app.press(KeyEvent.KEYCODE_BACK, 20)
            app.picture("set4-home")
            // The next one is built once Home has stood still again.
            app.settle(140)
            assertEquals("made ready again", 2, ShadowLog.getLogsForTag("KeptPages").count { it.msg == "preparing settings" })
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
            app.picture("set5-settings-again")
        }
    }

    /** Opened too soon to have been made ready: it still starts on its first page, and Search builds its list elsewhere. */
    @Test
    fun settingsOpenedAtOnceStartsOnItsFirstPage() {
        RemoteIdle.lastKeyAtMs = Long.MAX_VALUE / 2
        walk { app ->
            fun trail() = ShadowLog.getLogsForTag("ArcTrail").map { it.msg }.filter { it.startsWith("settings ") }
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 6)
            app.press(KeyEvent.KEYCODE_DPAD_UP, 6)
            repeat(6) { app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 2) }
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
            app.picture("set6-at-once")
            assertEquals(listOf("settings profiles"), trail())
            app.press(KeyEvent.KEYCODE_DPAD_UP, 30)
            app.picture("set7-search")
            assertEquals("settings search", trail().last())
        }
    }
}
