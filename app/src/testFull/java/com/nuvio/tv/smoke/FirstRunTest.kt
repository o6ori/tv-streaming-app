package com.nuvio.tv.smoke

import android.view.KeyEvent
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.nuvio.tv.core.setup.FirstRunStatus
import com.nuvio.tv.data.local.backupOnboardingStore
import com.nuvio.tv.data.repository.ArcBreadcrumbs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The first start, with nothing but the remote. */
@RunWith(RobolectricTestRunner::class)
class FirstRunTest : AppWalk() {
    /** Lists films and plays none, like the addon every new install has. */
    private val listsOnly = { PretendAddon(findsSources = false) }

    private fun page(): String = ArcBreadcrumbs.recent().last { "screen " in it && "none" !in it }.substringAfter("screen ").trim()
    private fun stored() = runBlocking { RuntimeEnvironment.getApplication().backupOnboardingStore().data.first() }
    private fun status() = stored()[stringPreferencesKey("first_run_status")]
    private fun skipped() = stored()[stringSetPreferencesKey("first_run_skipped")].orEmpty()

    @Test
    fun skippingEverythingEndsOnHome() = walk(listsOnly, FirstRunStatus.RUNNING) { app ->
        assertEquals("first_run", page())
        app.picture("f1-first-run")
        repeat(5) {
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 4)
            app.press(KeyEvent.KEYCODE_DPAD_CENTER, 10)
        }
        assertEquals(5, skipped().size)
        app.picture("f2-all-skipped")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 30)
        assertEquals("home", page())
        assertEquals("LATER", status())
        app.picture("f3-home-with-list")
        // The list on Home has to lead somewhere: it once opened a page with nothing left but "Go to Home".
        repeat(3) { app.press(KeyEvent.KEYCODE_DPAD_UP, 6) }
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
        assertEquals("first_run", page())
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
        assertEquals("first_run_service", page())
    }

    @Test
    fun backEndsOnHomeAndTheListThereGoesOn() = walk(listsOnly, FirstRunStatus.RUNNING) { app ->
        app.press(KeyEvent.KEYCODE_DPAD_DOWN, 4)
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 10)
        app.press(KeyEvent.KEYCODE_BACK, 30)
        assertEquals("home", page())
        repeat(3) { app.press(KeyEvent.KEYCODE_DPAD_UP, 6) }
        app.picture("f4-list-focused")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
        assertEquals("first_run", page())
        app.picture("f5-goes-on")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
        assertEquals("the phone was skipped, so the service is next", "first_run_service", page())
        app.picture("f6-service")
        app.press(KeyEvent.KEYCODE_BACK, 20)
        assertEquals("first_run", page())
    }

    @Test
    fun lookingAtThePhonePageIsNotAStepDone() = walk(listsOnly, FirstRunStatus.RUNNING) { app ->
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
        assertEquals("phone_setup", page())
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
        assertEquals("first_run", page())
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
        assertEquals("nothing came over, so the phone is offered again", "phone_setup", page())
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
        app.press(KeyEvent.KEYCODE_DPAD_DOWN, 4)
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 10)
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
        assertEquals("first_run_service", page())
    }

    @Test
    fun quittingHalfWayKeepsWhatWasSkipped() {
        walk(listsOnly, FirstRunStatus.RUNNING) { app ->
            repeat(2) {
                app.press(KeyEvent.KEYCODE_DPAD_DOWN, 4)
                app.press(KeyEvent.KEYCODE_DPAD_CENTER, 10)
            }
        }
        assertEquals("RUNNING", status())
        assertEquals(setOf("PHONE", "SERVICE"), skipped())
    }

    @Test
    fun theNextStartGoesOnWhereItStopped() = walk(listsOnly, FirstRunStatus.RUNNING, skipped = setOf("PHONE", "SERVICE")) { app ->
        assertEquals("first_run", page())
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
        assertEquals("addon_manager", page())
    }

    @Test
    fun anAppInUseNeverSeesIt() = walk(listsOnly, FirstRunStatus.OVER) { app ->
        assertEquals("home", page())
        repeat(3) { app.press(KeyEvent.KEYCODE_DPAD_UP, 6) }
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 20)
        assertFalse(page().startsWith("first_run"))
    }
}
