package com.nuvio.tv.ui.opening

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.ViewGroup
import com.nuvio.tv.R
import java.time.Duration
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Who gets the remote, and that nothing can keep the page covered. The drawing itself needs a TV. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class OpeningTest {
    private lateinit var activity: Activity

    @Before
    fun open() { activity = Robolectric.buildActivity(Activity::class.java).setup().get() }

    private fun covered(): Boolean = activity.findViewById<ViewGroup>(android.R.id.content).let { page ->
        (0 until page.childCount).any { page.getChildAt(it) is SurfaceView }
    }
    private fun dark(): Boolean = activity.findViewById<ViewGroup>(android.R.id.content).let { page ->
        (0 until page.childCount).any { (page.getChildAt(it).background as? ColorDrawable)?.color == activity.getColor(R.color.opening_stage) }
    }
    private fun Opening.press(key: Int, action: Int = KeyEvent.ACTION_DOWN, repeat: Int = 0) = onKey(KeyEvent(0, 0, action, key, repeat))
    private fun later(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test
    fun aPressEndsItAndIsNotPassedOn() {
        val opening = Opening.start(activity)!!
        assertTrue(covered())
        assertTrue(opening.press(KeyEvent.KEYCODE_DPAD_CENTER))
        assertTrue("its release belongs to it", opening.press(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_UP))
        later(600)
        assertFalse(covered())
        assertFalse("the next press is the page's", opening.press(KeyEvent.KEYCODE_DPAD_CENTER))
    }

    @Test
    fun thePageStaysHiddenUntilTheLightsAreDrawn() {
        val opening = Opening.start(activity)!!
        later(500)
        assertTrue(dark())
        opening.press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertFalse("a press shows it at once", dark())
    }

    @Test
    fun backEndsItInsteadOfTheApp() {
        assertTrue(Opening.start(activity)!!.press(KeyEvent.KEYCODE_BACK))
    }

    @Test
    fun theVolumeKeysStayTheTvs() {
        val opening = Opening.start(activity)!!
        assertFalse(opening.press(KeyEvent.KEYCODE_VOLUME_UP))
        later(600)
        assertTrue(covered())
    }

    @Test
    fun aKeyStillHeldFromOpeningTheAppDoesNotEndIt() {
        val opening = Opening.start(activity)!!
        assertTrue(opening.press(KeyEvent.KEYCODE_DPAD_CENTER, repeat = 3))
        later(600)
        assertTrue(covered())
    }

    @Test
    fun aTvThatCannotDrawItStillGetsItsPage() {
        val opening = Opening.start(activity)!!
        opening.pageStands()
        later(2_100)
        assertFalse(covered())
    }

    @Test
    fun aPageThatNeverComesDoesNotKeepItUpEither() {
        Opening.start(activity)
        later(12_500)
        assertFalse(covered())
    }

    @Test
    fun leavingTheAppEndsIt() {
        Opening.start(activity)!!.leave()
        assertFalse(covered())
    }

    @Test
    fun itStaysAwayWhenSwitchedOff() {
        OpeningPreferences(activity).animation = false
        assertNull(Opening.start(activity))
        OpeningPreferences(activity).animation = true
        assertNotNull(Opening.start(activity))
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertNull(Opening.start(activity))
    }
}
