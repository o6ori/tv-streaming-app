package com.nuvio.tv.ui.screens.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavController
import com.nuvio.tv.core.sports.LiveLink
import com.nuvio.tv.core.sports.LiveRequest
import com.nuvio.tv.core.sports.LiveRequests
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.sports.TwoVideosTest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Openly licensed films to check the player with, before any source is connected. Off, and never shown in the app,
 * unless `adb shell setprop debug.arc.film <name>` is set before the start; it then plays once Home has settled.
 */
internal enum class TestFilm(val title: String, val url: String) {
    /** (CC) Blender Foundation, mango.blender.org. Up to 1080p, in several qualities. */
    STEEL("Tears of Steel", "https://storage.googleapis.com/wvmedia/clear/h264/tears/tears.mpd"),
    /** (CC) Blender Foundation, www.bigbuckbunny.org. One small file. */
    BUNNY("Big Buck Bunny", "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4"),

    /** Public live test streams, behind a link that does not exist, to see the player go on by itself. */
    LIVE("Live test", "https://storage.googleapis.com/exoplayer-test-media-0/not-there.m3u8");

    companion object {
        fun named(name: String?): TestFilm? = entries.firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) }

        fun asked(): TestFilm? = runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
                .invoke(null, "debug.arc.film") as? String
        }.getOrNull().let(::named)
    }
}

/** Made for testing players, by the DASH Industry Forum and Unified Streaming. */
private val LIVE_TEST_STREAMS = listOf(
    LiveLink("https://livesim2.dashif.org/livesim2/testpic_2s/Manifest.mpd", "Live"),
    LiveLink("https://demo.unified-streaming.com/k8s/live/stable/live.isml/.m3u8", "Live 2")
)
private const val TEST_FILM_AFTER_HOME_MS = 6_000L

@Composable
internal fun TestFilmHost(navController: NavController) {
    LaunchedEffect(navController) {
        val twoVideos = TwoVideosTest.asked() != null
        val twoGames = TwoVideosTest.pageAsked()
        val film = TestFilm.asked() ?: if (twoVideos || twoGames) null else return@LaunchedEffect
        navController.currentBackStackEntryFlow.first { it.destination.route == Screen.Home.route }
        delay(TEST_FILM_AFTER_HOME_MS)
        if (twoGames) {
            LiveRequests.openTwo(LiveRequest("Test one", LIVE_TEST_STREAMS), LiveRequest("Test two", LIVE_TEST_STREAMS.reversed()))
            return@LaunchedEffect navController.navigate(Screen.TwoGames.route)
        }
        if (film == null) return@LaunchedEffect navController.navigate(TwoVideosTest.ROUTE)
        if (film == TestFilm.LIVE) LiveRequests.open(LiveRequest(film.title, listOf(LiveLink(film.url, "Gone")) + LIVE_TEST_STREAMS))
        navController.navigate(Screen.Player.createRoute(streamUrl = film.url, title = film.title, contentType = LiveRequests.TYPE.takeIf { film == TestFilm.LIVE }, returnToHomeOnBack = true))
    }
}
