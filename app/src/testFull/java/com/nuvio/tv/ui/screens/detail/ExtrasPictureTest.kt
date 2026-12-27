package com.nuvio.tv.ui.screens.detail

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.core.warnings.ContentWarning
import com.nuvio.tv.core.warnings.ContentWarningsAnswer
import com.nuvio.tv.domain.model.CombinedRating
import com.nuvio.tv.domain.model.DeviceUiPreferences
import com.nuvio.tv.domain.model.MDBListRatings
import com.nuvio.tv.domain.model.MDBListSettings
import com.nuvio.tv.domain.model.V2AppearancePreferences
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.smoke.savePicture
import com.nuvio.tv.ui.components.CombinedRatingButton
import com.nuvio.tv.ui.components.LocalPosterScores
import com.nuvio.tv.ui.components.PosterScoreStrip
import com.nuvio.tv.ui.components.rememberPosterScoreArt
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.v2.appearance.ResolvedAppearance
import com.nuvio.tv.ui.v2.scale.UiScaleDecision
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

/** Draws version 3's additions in the app's own look and presses the remote on them. */
@RunWith(RobolectricTestRunner::class)
class ExtrasPictureTest {
    private lateinit var activity: ComponentActivity

    private fun show(name: String, content: @Composable () -> Unit) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        activity.setContent {
            NuvioTheme(presentation = ResolvedAppearance(DeviceUiPreferences(), V2AppearancePreferences(), UiScaleDecision(100, "test"), playbackActive = false)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF0D0D0D)).padding(40.dp)) { content() }
            }
        }
        settle()
        activity.window.decorView.savePicture("extras-$name")
    }

    private fun settle(steps: Int = 24) = repeat(steps) {
        shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
        Thread.sleep(10)
    }

    private fun popUp() = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }

    private fun pictureOfPopUp(name: String) = checkNotNull(popUp()?.window).decorView.savePicture("extras-$name")

    private fun press(key: Int) {
        val target = popUp()
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
            if (target != null) target.dispatchKeyEvent(KeyEvent(action, key)) else activity.dispatchKeyEvent(KeyEvent(action, key))
        }
        settle()
    }

    private val ratings = MDBListRatings(imdb = 8.1, tomatoes = 94.0, audience = 88.0, metacritic = 79.0, trakt = 82.0, letterboxd = 4.1)

    @Test
    fun `scores stand along the bottom of posters`() {
        val answers = mapOf(
            "all" to ratings,
            "rotten" to MDBListRatings(imdb = 4.9, tomatoes = 31.0),
            "one" to MDBListRatings(imdb = 7.0),
            "full" to MDBListRatings(imdb = 10.0, tomatoes = 100.0, metacritic = 100.0)
        )
        show("scores") {
            val art = rememberPosterScoreArt(flowOf(MDBListSettings(enabled = true, apiKey = "x")), { 10_000L }) { id, _ -> answers[id] }
            CompositionLocalProvider(LocalPosterScores provides art) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    listOf("all", "rotten", "one", "full", "none").forEach { id -> Poster(id, Modifier.size(126.dp, 189.dp)) }
                    Poster("all", Modifier.size(160.dp, 90.dp))
                }
            }
        }
        // The little logos are read from disk, in real time.
        settle(200)
        activity.window.decorView.savePicture("extras-scores")
        val picture = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        activity.window.decorView.draw(Canvas(picture))
        // Just inside each poster's lower edge, left of the scores: dark where a strip is.
        fun edge(poster: Int) = android.graphics.Color.luminance(picture.getPixel(2 * (40 + poster * 142 + 20), 2 * (40 + 187)))
        assertTrue("with scores ${edge(0)}, without ${edge(4)}", edge(0) < edge(4) / 2)
    }

    @Composable
    private fun Poster(id: String, size: Modifier) {
        Box(size.clip(RoundedCornerShape(12.dp)).background(Brush.verticalGradient(listOf(Color(0xFFE8B27D), Color(0xFF7DB6E8))))) {
            PosterScoreStrip(id, "movie", Modifier.matchParentSize())
        }
    }

    @Test
    fun `OK on the combined score shows each source and OK closes it`() {
        val focus = FocusRequester()
        show("combined") {
            CombinedRatingButton(
                CombinedRating(8.3, 5), ratings, listOf("imdb", "tomatoes", "audience", "metacritic", "trakt", "letterboxd"),
                Modifier.focusRequester(focus)
            )
        }
        activity.runOnUiThread { focus.requestFocus() }
        settle()
        activity.window.decorView.savePicture("extras-combined")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue("opened", popUp() != null)
        pictureOfPopUp("combined-open")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("closed", null, popUp())
    }

    @Test
    fun `warnings can be read and left with the remote`() {
        var closed = 0
        val warnings = listOf("a dog dies" to 412, "someone cries" to 120, "a gun is fired" to 88, "there are flashing lights" to 3)
            .map { (topic, yes) -> ContentWarning(topic, yes, 2) }
        show("warnings-behind") { ContentWarningsDialog("Old Yeller", { ContentWarningsAnswer.Known(warnings) }) { closed++ } }
        pictureOfPopUp("warnings")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, closed)
    }

    @Test
    fun `a recap can be read and left with the remote`() {
        var closed = 0
        val lines = (1..12).map { RecapLine(it, "Part $it", "What happened in part $it, told in one line that is long enough to need a second one on the TV.") }
        show("recap-behind") { SeasonRecapDialog(1, lines) { closed++ } }
        pictureOfPopUp("recap")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, closed)
    }

    @Test
    fun `an episode is searched for in a pop-up`() {
        val episodes = (1..20).map {
            Video(id = "e$it", title = "Part $it", released = null, thumbnail = null, season = 1, episode = it, overview = "A house by the sea.")
        }
        show("search-behind") { EpisodeSearchDialog(episodes, isWatched = { false }, hideUnwatched = false, onPick = {}, onDismiss = {}) }
        pictureOfPopUp("search")
    }
}
