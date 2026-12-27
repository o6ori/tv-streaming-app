package com.nuvio.tv.smoke

import android.view.KeyEvent
import com.nuvio.tv.ui.navigation.RemoteIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

/** While Home stands still the sources page is built once, out of sight, to make their first real visit quick. */
@RunWith(RobolectricTestRunner::class)
class RehearsalTest : AppWalk() {
    private fun held() = ShadowLog.getLogsForTag("KeptPages").map { it.msg }.filter { "rehears" in it }

    @Test
    fun rehearsalsAskForNothingAndLeaveTheRemoteOnHome() {
        val addon = PretendAddon()
        walk({ addon }) { app ->
            app.settle(80)
            app.picture("h1-after")
            assertEquals(listOf("rehearsing sources", "rehearsed sources"), held())
            // The remote is still on Home, also for Back: a title opens, closes, and opens again.
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 30)
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 50)
            app.picture("h2-title")
            app.press(KeyEvent.KEYCODE_BACK, 80)
            app.picture("h3-back")
            assertEquals("held once only", 2, held().size)
            assertTrue(addon.asked.toString(), addon.asked.none { "rehearsal" in it })
        }
    }

    /** A press while a page is being rehearsed moves Home as ever. */
    @Test
    fun aPressDuringARehearsalMovesHome() {
        // Starting the app here lets hours pass between two frames: no rehearsal before the walk begins.
        RemoteIdle.lastKeyAtMs = Long.MAX_VALUE / 2
        walk { app ->
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 20)
            assertEquals(emptyList<String>(), held())
            listOf("sources" to KeyEvent.KEYCODE_DPAD_DOWN).forEach { (page, key) ->
                var steps = 0
                while ("rehearsing $page" !in held() && steps++ < 200) app.settle(1)
                app.settle(2)
                app.picture("h4-$page-before")
                assertEquals("rehearsing $page", held().last())
                app.press(key, 0, steps = 1)
                app.settle(30)
                app.picture("h5-$page-pressed")
            }
        }
    }
}
