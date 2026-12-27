package com.nuvio.tv.smoke

import android.view.KeyEvent
import com.nuvio.tv.ui.navigation.RemoteIdle
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Rates a title with the remote, without any service connected. */
@RunWith(RobolectricTestRunner::class)
class RatingWalkTest : AppWalk() {
    @Test
    fun aTitleIsRatedWithoutAnAccount() {
        RemoteIdle.lastKeyAtMs = Long.MAX_VALUE / 2
        walk { app ->
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 20)
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
            repeat(4) { app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 4) }
            app.picture("r1-star")
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
            repeat(7) { app.pressInPopUp(KeyEvent.KEYCODE_DPAD_RIGHT, 0) }
            app.pictureOfPopUp("r2-panel")
            app.pressInPopUp(KeyEvent.KEYCODE_DPAD_CENTER, 30)
            app.picture("r3-rated")
            val kept = RuntimeEnvironment.getApplication().filesDir.walk().filter { it.isFile && "own_ratings" in it.name }
            assertTrue("the rating is kept", kept.any { "\"rating\":7" in it.readText() })
            val taste = RuntimeEnvironment.getApplication().filesDir.walk().filter { it.isFile && "scout" in it.name && it.extension == "preferences_pb" }
            assertTrue("the picks learn from it", taste.any { "rating:" in it.readText() })
        }
    }
}
