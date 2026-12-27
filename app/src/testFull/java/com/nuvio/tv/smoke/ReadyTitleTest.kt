package com.nuvio.tv.smoke

import android.view.KeyEvent
import com.nuvio.tv.NuvioApplication
import com.nuvio.tv.ui.navigation.RemoteIdle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

/** The page of the title the remote rests on is built out of sight, and shown when OK is pressed. */
@RunWith(RobolectricTestRunner::class)
class ReadyTitleTest : AppWalk() {
    private fun said() = ShadowLog.getLogsForTag("ReadyTitles").map { it.msg }

    @Test
    fun theTitleRestedOnIsReadyAndOpens() {
        val addon = PretendAddon()
        walk({ addon }) { app ->
            // With this on, an opened title looks for its sources at once.
            app.onActivity { runBlocking { (it.application as NuvioApplication).playerSettingsDataStore.setSpeculativeStreamSearchEnabled(true) } }
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 110)
            app.picture("r1-resting")
            assertTrue(said().toString(), said().last().endsWith("is being made ready"))
            // Not opened yet: nothing was looked for that only an opened title needs.
            assertTrue(addon.asked.toString(), addon.asked.none { it.startsWith("/stream/") })
            // The remote is still on Home, and moves there.
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 110)
            app.picture("r2-next")
            val made = said().size
            assertTrue(addon.asked.toString(), addon.asked.none { it.startsWith("/stream/") })
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 0, steps = 12)
            app.picture("r3-opening")
            assertTrue(said().toString(), said().last().endsWith("was ready"))
            app.settle(50)
            app.picture("r4-open")
            assertTrue(addon.asked.toString(), addon.asked.any { it.startsWith("/stream/") })
            // Down to the rows and back, to the sources and back, and home again.
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 50)
            app.picture("r5-sources")
            app.press(KeyEvent.KEYCODE_BACK, 50)
            app.picture("r6-title-again")
            assertEquals("the same page serves the whole visit", made + 1, said().size)
            app.press(KeyEvent.KEYCODE_BACK, 50)
            app.press(KeyEvent.KEYCODE_BACK, 110)
            app.picture("r7-home")
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 50)
            app.picture("r8-opened-again")
        }
    }

    /** OK sooner than that opens the title as before. */
    @Test
    fun aTitleOpenedBeforeItsPageIsReadyBuildsItsOwn() {
        walk { app ->
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 4)
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 0, steps = 4)
            val before = said().size
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 50)
            app.picture("r9-own")
            assertTrue(said().toString(), said().drop(before).none { it.endsWith("was ready") })
            assertTrue(said().toString(), said().last().endsWith("is built now"))
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 50)
            app.picture("r9-sources")
            app.press(KeyEvent.KEYCODE_BACK, 50)
            app.picture("r9-own-again")
            assertEquals("the same page serves the whole visit", 1, said().drop(before).count { it.endsWith("is built now") })
            app.press(KeyEvent.KEYCODE_BACK, 50)
            app.press(KeyEvent.KEYCODE_BACK, 60)
            app.picture("r9-home")
        }
    }

    /** While browsing no page is built, or the presses would wait for it. */
    @Test
    fun browsingBuildsNoPages() {
        RemoteIdle.lastKeyAtMs = Long.MAX_VALUE / 2
        walk { app ->
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 22)
            repeat(4) { app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 22) }
            assertEquals(emptyList<String>(), said())
            // Nor for a title that is open already, however long that stays so.
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 100)
            assertTrue(said().toString(), said().none { it.endsWith("made ready") })
            app.picture("r10-open")
        }
    }
}
