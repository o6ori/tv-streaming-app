package com.nuvio.tv.smoke

import android.net.ConnectivityManager
import android.view.KeyEvent
import java.util.concurrent.CopyOnWriteArrayList
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Play starts the best source; the list is one button away; a source that is broken hands over to the next. */
@RunWith(RobolectricTestRunner::class)
class PlayBestSourceTest : AppWalk() {
    private val films = CopyOnWriteArrayList<String>()
    private fun addon(answer: (String) -> MockResponse) = PretendAddon(video = { file -> films += file; answer(file) })

    @Test
    fun playStartsASourceAndABrokenOneHandsOver() {
        walk({ addon { MockResponse().setResponseCode(404) } }) { app ->
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 20)
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 110)
            app.picture("p1-title")
            assertEquals("looking is not playing", emptyList<String>(), films)
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 200)
            app.picture("p2-after-play")
            assertEquals("best first, then the next best", listOf("2160p", "1080p", "720p"), films.distinct().map { it.split('.')[1] })
        }
    }

    @Test
    fun withoutAConnectionNoOtherSourcesAreTried() {
        walk({ addon { MockResponse().setResponseCode(404) } }) { app ->
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 20)
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 110)
            shadowOf(RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)).clearAllNetworks()
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 200)
            app.picture("p5-offline")
            // Kept for the whole run of the tests, so the next one would start offline.
            com.nuvio.tv.core.network.NetworkValidation.note(true)
            assertTrue(films.toString(), films.distinct().size <= 1)
        }
    }

    @Test
    fun theListIsOneButtonAway() {
        walk({ addon { MockResponse().setResponseCode(404) } }) { app ->
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 20)
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 110)
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 10)
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 110)
            app.picture("p3-list")
            assertEquals(emptyList<String>(), films)
            app.press(KeyEvent.KEYCODE_BACK, 40)
            app.picture("p4-title-again")
            assertTrue(films.isEmpty())
        }
    }
}
