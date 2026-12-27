package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.nuvio.tv.domain.model.WatchedTitlesMode
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w960dp-h540dp-xhdpi")
class SettingsPreviewsTest {
    @get:Rule
    val compose = createComposeRule()

    private var posterWidth by mutableIntStateOf(104)

    private fun showPosters(motion: Boolean) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            NuvioTheme {
                CompositionLocalProvider(LocalPreviewMotion provides motion) { PosterStylePreview(posterWidth, 12, labels = true) }
            }
        }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(52.dp, width())
        posterWidth = 176
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
    }

    private fun width() = compose.onNodeWithTag(SettingsPreviewTags.POSTER, useUnmergedTree = true).getUnclippedBoundsInRoot().width

    @Test
    fun `with motion off a preview jumps straight to the new look`() {
        showPosters(motion = false)
        assertEquals(88.dp, width())
    }

    @Test
    fun `with motion on a preview glides there and then stands still`() {
        showPosters(motion = true)
        assertTrue("${width()}", width() > 52.dp && width() < 88.dp)
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(88.dp, width())
    }

    @Test
    fun `the watched preview shows the mark, and nothing once watched titles are hidden`() {
        var mode by mutableStateOf(WatchedTitlesMode.SHOW)
        compose.setContent { NuvioTheme { WatchedMarksPreview(mode) } }
        fun marks() = compose.onAllNodesWithContentDescription("Watched", useUnmergedTree = true).fetchSemanticsNodes().size
        assertEquals(1, marks())
        mode = WatchedTitlesMode.HIDE
        compose.waitForIdle()
        assertEquals(0, marks())
    }

    @Test
    fun `the skip preview follows its switch`() {
        var on by mutableStateOf(true)
        compose.setContent { NuvioTheme { SkipButtonPreview(on) } }
        compose.onNodeWithText("Skip intro", useUnmergedTree = true).assertExists()
        on = false
        compose.waitForIdle()
        compose.onNodeWithText("Skip intro", useUnmergedTree = true).assertDoesNotExist()
    }
}
