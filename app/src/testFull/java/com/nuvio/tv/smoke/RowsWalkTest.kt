package com.nuvio.tv.smoke

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import com.nuvio.tv.core.tmdb.TmdbKey
import okhttp3.HttpUrl.Companion.toHttpUrl
import com.nuvio.tv.launcher.AppIconDefault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Walks the rows on Home: the posters pass under the wide frame, and each row opens around it. */
@RunWith(RobolectricTestRunner::class)
class RowsWalkTest : AppWalk() {
    @Test
    fun theRowsPassUnderTheFrame() = walk { app ->
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 20)
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 20)
        // Part way through a step, and at rest.
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 0, steps = 2)
        app.picture("r1-sliding")
        app.settle(20)
        app.picture("r2-right")
        app.press(KeyEvent.KEYCODE_DPAD_DOWN, 0, steps = 2)
        app.picture("r3-going-down")
        app.settle(20)
        app.picture("r4-down")
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 10)
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 10)
        app.picture("r5-down-right")
        app.press(KeyEvent.KEYCODE_DPAD_UP, 20)
        app.picture("r6-up")
        app.press(KeyEvent.KEYCODE_DPAD_LEFT, 10)
        app.picture("r7-left")
        repeat(12) { app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 0) }
        app.settle(20)
        app.picture("r8-end")
    }

    /** More rows than fit: each one the remote reaches must stand exactly where the frame is. */
    @Test
    fun everyRowMeetsTheFrame() = walk({ PretendAddon((1..6).map { "row$it" to "Row $it" }) }) { app ->
        (2..5).forEach { row ->
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 20)
            app.picture("d$row-down")
        }
    }

    /** A press along the row while the rows are still on their way must not leave them standing half way. */
    @Test
    fun aPressOnTheWayDoesNotStopTheRows() = walk({ PretendAddon((1..6).map { "row$it" to "Row $it" }) }) { app ->
        app.press(KeyEvent.KEYCODE_DPAD_DOWN, 20)
        (1..4).forEach { steps ->
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 0, steps = steps)
            app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 0, steps = 1)
            app.settle(24)
            app.picture("i$steps-interrupted")
        }
    }

    /** Rows arrive one after the other: the last ones get their details too, also when their list only names its titles. */
    @Test
    fun everyRowShowsItsDetails() = walk({
        PretendAddon(listOf("popular" to "Popular", "new" to "New", "bare1" to "Bare 1", "bare2" to "Bare 2"))
    }) { app ->
        (1..5).forEach { row ->
            app.press(KeyEvent.KEYCODE_DPAD_DOWN, 40)
            app.picture("b$row-down")
            assertTrue("no details under row $row", app.wordsUnderTheFrame())
        }
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 40)
        app.picture("b6-right")
        assertTrue("no details after a press along the last row", app.wordsUnderTheFrame())
    }

    /** Eight titles: seven presses reach the last one, the next goes back to the first, and a held key stays at the end. */
    @Test
    fun theEndOfARowLeadsBackToItsStart() = walk { app ->
        val first = app.frame()
        repeat(7) { app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 20) }
        app.picture("l1-last")
        val last = app.frame()
        assertTrue("the row did not move", first != last)
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 0, steps = 2)
        app.picture("l2-going-back")
        app.settle(40)
        app.picture("l3-first-again")
        assertEquals(first, app.frame())
        // And on from there, as from any first title.
        app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 20)
        assertTrue("stuck on the first title", first != app.frame())
        app.press(KeyEvent.KEYCODE_DPAD_LEFT, 30)
        assertEquals(first, app.frame())
        // Up still reaches the menu, and Down the next row.
        app.press(KeyEvent.KEYCODE_DPAD_DOWN, 30)
        app.picture("l4-down")
    }

    /** The title standing under the wide frame, by the colours of its picture. */
    private fun ActivityScenario<AppIconDefault>.frame(): List<Int> {
        var colours = emptyList<Int>()
        onActivity {
            val view = it.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            colours = (100..800 step 100).map { x -> bitmap.getPixel(x, 400) }
        }
        return colours
    }

    /** The streaming service cards stand among the rows once there is a TMDB key, and open. */
    @Test
    fun aTitleWithNoSourceLeadsToTheAddons() = walk({ PretendAddon(findsSources = false) }) { app ->
        app.press(KeyEvent.KEYCODE_DPAD_DOWN, 40)
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 60)
        app.picture("n1-title")
        app.press(KeyEvent.KEYCODE_DPAD_CENTER, 60)
        app.picture("n2-addons")
        app.press(KeyEvent.KEYCODE_BACK, 40)
        app.picture("n3-back")
    }

    @Test
    fun theServiceCardsShowAndOpenAsRows() {
        TmdbKey.init(RuntimeEnvironment.getApplication())
        TmdbKey.save("0123456789abcdef0123456789abcdef")
        val addon = PretendAddon()
        askForTmdbAt(addon.url)
        try {
            walk({ addon }) { app ->
                app.picture("s1-cards")
                app.press(KeyEvent.KEYCODE_DPAD_CENTER, 60)
                app.picture("s3-open")
                app.press(KeyEvent.KEYCODE_DPAD_RIGHT, 30)
                app.picture("s3b-right")
                repeat(2) { app.press(KeyEvent.KEYCODE_DPAD_DOWN, 30) }
                app.picture("s3c-new-movies")
                app.press(KeyEvent.KEYCODE_BACK, 40)
                app.picture("s4-back")
                val asked = addon.asked.filter { "/3/discover/" in it && "with_watch_providers" in it }
                assertTrue(asked.toString(), asked.any { "/movie" in it && "primary_release_date.desc" in it && "vote_count.gte=20" in it && "release_date.lte=" in it })
                assertTrue(asked.toString(), asked.any { "/tv" in it && "vote_average.desc" in it && "vote_count.gte=300" in it })
            }
        } finally {
            TmdbKey.save("")
        }
    }

    /** TMDB is the pretend add-on's server for this app: its address sits in the one Retrofit the app has for it. */
    private fun askForTmdbAt(address: String) {
        val app = RuntimeEnvironment.getApplication() as dagger.hilt.internal.GeneratedComponentManager<*>
        val component = app.generatedComponent()
        val retrofit = generateSequence<Class<*>>(component.javaClass) { it.superclass }.flatMap { it.declaredFields.asSequence() }
            .first { it.name.contains("tmdbRetrofit", ignoreCase = true) }.apply { isAccessible = true }.get(component)
            .let { (it as javax.inject.Provider<*>).get() as retrofit2.Retrofit }
        retrofit2.Retrofit::class.java.getDeclaredField("baseUrl").apply { isAccessible = true }.set(retrofit, address.plus("/3/").toHttpUrl())
    }

    private fun ActivityScenario<AppIconDefault>.wordsUnderTheFrame(): Boolean {
        var bright = 0
        onActivity {
            val view = it.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            // Both lines: the facts and the first line of the story.
            for (lines in listOf(690..720, 728..760)) {
                val here = lines.sumOf { y -> (36..900).count { x -> Color.luminance(bitmap.getPixel(x, y)) > .3f } }
                bright = if (lines.first == 690) here else minOf(bright, here)
            }
        }
        return bright > 100
    }
}
