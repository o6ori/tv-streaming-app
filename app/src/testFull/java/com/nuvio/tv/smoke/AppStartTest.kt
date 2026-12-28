package com.nuvio.tv.smoke

import android.view.KeyEvent
import com.nuvio.tv.data.repository.ArcBreadcrumbs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Starts the app and visits every page. */
@RunWith(RobolectricTestRunner::class)
class AppStartTest : AppWalk() {
    @Test
    fun theAppStartsAndCanBeWalkedWithTheRemote() = walk { app ->
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 20)
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 20)
        app.picture("1-home")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.picture("2-title")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 60)
        app.picture("3-sources")
        app.press(KeyEvent.KEYCODE_BACK, 20)
        app.press(KeyEvent.KEYCODE_BACK, 20)
        app.picture("3b-home-again")
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 6)
        app.picture("3c-home-right")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.picture("3d-other-title")
        app.press(KeyEvent.KEYCODE_BACK, 20)
        app.press(KeyEvent.KEYCODE_BACK, 20)
        app.press(KeyEvent.KEYCODE_DPAD_UP, 6)
        app.picture("4-menu")
        app.press(KeyEvent.KEYCODE_DPAD_LEFT, 4)
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.picture("5-search")
        app.press(KeyEvent.KEYCODE_DPAD_UP, 6)
        app.picture("5b-search-up")
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 4)
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 4)
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.picture("7-shows")
        app.press(KeyEvent.KEYCODE_DPAD_UP, 6)
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 4)
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.picture("6-movies")
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 10)
        app.press(KeyEvent.KEYCODE_DPAD_UP, 6)
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 4)
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.picture("5c-for-you")
        app.press(KeyEvent.KEYCODE_DPAD_UP, 6)
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 4)
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 40)
        app.picture("8-settings")
        app.press(KeyEvent.KEYCODE_DPAD_DOWN, 6)
        app.press(KeyEvent.KEYCODE_DPAD_DOWN, 6)
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 6)
        app.picture("9-settings-page")
    }

    @Test
    fun everyStartOpensOnTheProfilesAlsoWithASingleOne() = walk(profiles = true) { app ->
        app.picture("0-profiles")
        app.onActivity { assertFalse("Home was reached without a pick", home()) }
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 60)
        app.picture("0-profile-picked")
        app.onActivity { assertTrue("the pick leads to Home", home()) }
    }

    private fun home() = ArcBreadcrumbs.recent().lastOrNull { "screen " in it && "none" !in it }?.contains("home") == true
}
