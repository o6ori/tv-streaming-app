package com.nuvio.tv.smoke

import android.os.Looper
import android.view.KeyEvent
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.test.core.app.ActivityScenario
import com.nuvio.tv.MainActivity
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * What the pages take of the small Fire TV Stick's memory only to be drawn, see [OwnSurface]. It has 1 GB for everything,
 * and once that runs short the pages built beforehand are let go, so that each first visit is slow again.
 */
@RunWith(RobolectricTestRunner::class)
class OwnSurfacesTest : AppWalk() {
    private val tooMuch = mutableListOf<String>()

    @Test
    fun aPageAtRestIsDrawnStraightOntoTheScreen() = walk({ PretendAddon((1..6).map { "row$it" to "Row $it" }) }) { app ->
        app.settle(AFTER_REHEARSAL)
        app.atRest("1-home")
        app.press(KEYCODE_DPAD_RIGHT, 20)
        app.press(KEYCODE_DPAD_DOWN, 20)
        app.atRest("2-home-down")
        app.press(KEYCODE_DPAD_CENTER, 60)
        app.atRest("3-title")
        app.press(KEYCODE_BACK, 30)
        repeat(2) { app.press(KEYCODE_DPAD_UP, 12) }
        listOf("4-search", "5-shows", "6-movies", "7-for-you", "8-settings").forEachIndexed { page, name ->
            if (page > 0) app.toTheMenu(page)
            app.towardsPage(page)
            app.press(KEYCODE_DPAD_CENTER, 40)
            app.atRest(name)
        }
        assertEquals("", tooMuch.joinToString("\n"))
    }

    @Test
    fun theSourcesAreDrawnStraightOntoTheScreen() = walk { app ->
        app.press(KEYCODE_DPAD_CENTER, 60)
        app.press(KEYCODE_DPAD_CENTER, 60)
        app.press(KEYCODE_BACK, 30)
        // Its picture, faded and shaded, is kept as one: the list glides over it.
        app.atRest("9-sources", mostKb = 1920 * 1088 * 4 / 1024)
        assertEquals("", tooMuch.joinToString("\n"))
    }

    @Test
    fun aChangeOfPagesTakesNoSurfaceTheSizeOfTheScreen() = walk { app ->
        app.settle(AFTER_REHEARSAL)
        app.press(KEYCODE_DPAD_CENTER, 0, steps = 0)
        app.onTheWay("to a title")
        app.settle(40)
        app.press(KEYCODE_BACK, 0, steps = 0)
        app.onTheWay("back from the title")
        app.settle(20)
        app.press(KEYCODE_DPAD_UP, 6)
        listOf("Search", "Shows", "Movies", "For you", "Settings").forEachIndexed { page, name ->
            if (page > 0) app.toTheMenu(page)
            app.towardsPage(page)
            app.press(KEYCODE_DPAD_CENTER, 0, steps = 0)
            app.onTheWay("to $name")
            app.settle(30)
        }
        app.press(KEYCODE_BACK, 0, steps = 0)
        app.onTheWay("back from Settings")
        assertEquals("", tooMuch.joinToString("\n"))
    }

    /** From the letters of Search the typed words come first. */
    private fun ActivityScenario<com.nuvio.tv.launcher.AppIconDefault>.toTheMenu(page: Int) =
        repeat(if (page == 1) 2 else 1) { press(KEYCODE_DPAD_UP, 6) }

    /** Search is left of Home, so the page after it is two steps to the right. */
    private fun ActivityScenario<com.nuvio.tv.launcher.AppIconDefault>.towardsPage(page: Int) = when (page) {
        0 -> press(KEYCODE_DPAD_LEFT, 4)
        1 -> repeat(2) { press(KEYCODE_DPAD_RIGHT, 4) }
        else -> press(KEYCODE_DPAD_RIGHT, 4)
    }

    /** The presses that come most often, and that must follow the finger. */
    @Test
    fun movingAlongTheRowsTakesNoSurface() = walk({ PretendAddon((1..6).map { "row$it" to "Row $it" }) }) { app ->
        app.press(KEYCODE_DPAD_DOWN, 40)
        listOf(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_UP).forEach { key ->
            app.press(key, 0, steps = 0)
            app.onTheWay(KeyEvent.keyCodeToString(key).substringAfterLast('_').lowercase(), largeBytes = 0)
            app.settle(20)
        }
        assertEquals("", tooMuch.joinToString("\n"))
    }

    private fun ActivityScenario<out MainActivity>.atRest(name: String, mostKb: Int = 64) {
        picture("surfaces-$name")
        onActivity {
            val all = it.window.decorView.ownSurfaces()
            val kilobytes = all.sumOf(OwnSurface::bytes) / 1024
            File("build/pictures/surfaces-$name.txt").writeText("${all.size} surfaces, $kilobytes kB\n" + all.joinToString("\n"))
            if (kilobytes > mostKb) tooMuch += "$name: ${all.size} surfaces, $kilobytes kB, such as " +
                all.sortedByDescending(OwnSurface::bytes).take(3).joinToString("; ")
        }
    }

    /** Frame by frame, for as long as a change of pages can take. */
    private fun ActivityScenario<out MainActivity>.onTheWay(name: String, largeBytes: Int = LARGE_BYTES) {
        val large = linkedSetOf<String>()
        val seen = StringBuilder()
        repeat(40) { frame ->
            shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
            onActivity { app ->
                val all = app.window.decorView.ownSurfaces()
                all.forEach { seen.append("%2d ".format(frame)).append(it).append('\n') }
                all.filter { it.bytes > largeBytes }.forEach { large += "${it.width}x${it.height} at ${it.where.substringAfter("at ").take(60)}" }
            }
        }
        File("build/pictures/surfaces-way-${name.replace(' ', '-').lowercase()}.txt").writeText(seen.toString())
        if (large.isNotEmpty()) tooMuch += "$name: ${large.joinToString("; ")}"
    }

    private companion object {
        /** Home builds the sources page once, far out of sight, and lets it go again within a second. */
        const val AFTER_REHEARSAL = 200

        /** A quarter of the screen. */
        const val LARGE_BYTES = 1920 * 1080 * 4 / 4
    }
}
