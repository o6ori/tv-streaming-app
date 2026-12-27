package com.nuvio.tv.smoke

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import com.nuvio.tv.MainActivity
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Play does not wait for a slow add-on once a quick one has a great source. The times go to build/pictures/start-times.txt. */
@RunWith(RobolectricTestRunner::class)
class StartTimeWalkTest : AppWalk() {
    /** An add-on with one source, that takes [ms] to find it. */
    private class SlowSource(ms: Long, file: String, size: Long) : AutoCloseable {
        @Volatile var askedAt = 0L
        @Volatile var filmAt = 0L
        private val server = MockWebServer()
        val url: String get() = server.url("/").toString().trimEnd('/')

        init {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    val body = when {
                        path == "/manifest.json" -> JSONObject().put("id", "app.test.after$ms").put("version", "1.0.0").put("name", "After $ms").put("description", "")
                            .put("resources", JSONArray(listOf("stream"))).put("types", JSONArray(listOf("movie"))).put("idPrefixes", JSONArray(listOf("tt"))).put("catalogs", JSONArray())
                        path.startsWith("/stream/") -> {
                            if (askedAt == 0L) askedAt = System.nanoTime()
                            JSONObject().put("streams", JSONArray(listOf(JSONObject().put("name", "After $ms").put("title", file).put("url", "$url/video/$file")
                                .put("behaviorHints", JSONObject().put("filename", file).put("videoSize", size)))))
                        }
                        else -> {
                            if (path.startsWith("/video/") && filmAt == 0L) filmAt = System.nanoTime()
                            return MockResponse().setResponseCode(404)
                        }
                    }
                    return MockResponse().setHeader("Content-Type", "application/json").setBody(body.toString())
                        .apply { if (path.startsWith("/stream/")) setHeadersDelay(ms, TimeUnit.MILLISECONDS) }
                }
            }
            server.start()
        }

        override fun close() = server.shutdown()
    }

    private val scratch by lazy { Canvas(Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)) }

    /** The app's clock goes as fast as the real one, or waiting in the app and waiting for an add-on could not be compared. */
    private fun ActivityScenario<out MainActivity>.live(ms: Long, until: () -> Boolean = { false }) {
        val start = System.nanoTime()
        var given = 0L
        var rounds = 0
        while (!until() && given < ms) {
            Thread.sleep(10)
            val now = (System.nanoTime() - start) / 1_000_000
            shadowOf(Looper.getMainLooper()).idleFor(now - given, TimeUnit.MILLISECONDS)
            given = now
            // Some work waits for a drawn frame.
            if (++rounds % 5 == 0) onActivity { it.window.decorView.draw(scratch) }
        }
    }

    private fun ActivityScenario<out MainActivity>.key(key: Int) = onActivity {
        it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        it.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    }

    private fun timed(name: String, onThePageMs: Long): Long {
        var took = -1L
        SlowSource(700, "Film.2016.2160p.WEB-DL.DDP5.1.HDR10.H.265-FLUX.mkv", 14_200_000_000).use { quick ->
            SlowSource(8_000, "Film.2016.1080p.WEB-DL.DDP5.1.H.264-FLUX.mkv", 6_000_000_000).use { slow ->
                walk({ PretendAddon(findsSources = false) }) { app ->
                    app.onActivity { runBlocking { it.addonRepository.addAddon(quick.url); it.addonRepository.addAddon(slow.url) } }
                    // The walk switched it off to forget the last walk's sources; the app itself has it on.
                    com.nuvio.tv.core.stream.StreamPrefetchCache.updatePolicy(profile = 1, enabled = true)
                    app.settle(40)
                    app.press(KeyEvent.KEYCODE_DPAD_DOWN, 20)
                    app.key(KeyEvent.KEYCODE_DPAD_CENTER)
                    app.live(onThePageMs)
                    app.picture("start-${onThePageMs}")
                    val pressed = System.nanoTime()
                    app.key(KeyEvent.KEYCODE_DPAD_CENTER)
                    app.live(12_000) { quick.filmAt != 0L || slow.filmAt != 0L }
                    app.picture("start-${onThePageMs}-played")
                    took = (quick.filmAt - pressed) / 1_000_000
                    assertTrue("the great source plays", quick.filmAt != 0L)
                    assertEquals("not the slow one", 0L, slow.filmAt)
                    File("build/pictures/start-times.txt").appendText("$name: Play to film ${took} ms, sources asked ${(quick.askedAt - pressed) / 1_000_000} ms from Play\n")
                }
            }
        }
        return took
    }

    @Test
    fun playWhileTheTitlesOwnSearchRunsDoesNotWaitForTheSlowAddOn() = assertTrue(timed("after 3 s on the page", 3_000) < 2_500)

    @Test
    fun playAfterReadingThePageDoesNotWaitForTheSlowAddOn() = assertTrue(timed("after 6 s on the page", 6_000) < 2_500)

    @Test
    fun playAtOnceDoesNotWaitForTheSlowAddOn() = assertTrue(timed("at once", 600) < 2_800)
}
