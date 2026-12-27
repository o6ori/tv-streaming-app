package com.nuvio.tv.ui.v2.player

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.nuvio.tv.domain.model.ScoutRating
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.player.TrackInfo
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land", application = android.app.Application::class)
class V2PauseScreenTest {
    @get:Rule
    val compose = createComposeRule()
    private val done = mutableListOf<String>()
    private var rating by mutableStateOf<ScoutRating?>(null)

    private fun show(rates: Boolean = true) {
        compose.setContent {
            NuvioTheme {
                val play = remember { FocusRequester() }
                val bar = remember { FocusRequester() }
                LaunchedEffect(Unit) { play.requestFocus() }
                V2PauseScreen(
                    title = PauseTitle("A Series", "S3: E9 “Fire Pink”", null), rating = rating, onRate = if (rates) ({ rating = it }) else null,
                    choices = listOf("English", "Subtitles off").map { label ->
                        PauseChoice(label, remember { FocusRequester() }) { done += label }
                    },
                    playFocus = play, progressFocus = bar, restartFocus = remember { FocusRequester() }, nextFocus = remember { FocusRequester() }, aboveSkipFocus = remember { FocusRequester() }, skipFocus = null,
                    onBack = { done += "back" }, onRestart = { done += "restart" }, onNext = { done += "next" }, onPlay = { done += "play" }, onPlayFocused = {}, onInteraction = {},
                    middleShown = true, middleModifier = Modifier, timelineModifier = Modifier, elapsed = { Text("56:10") }, remaining = { Text("06:42") }
                ) { up, down -> Box(Modifier.testTag("bar").fillMaxWidth().height(20.dp).focusRequester(bar).focusProperties { this.up = up; this.down = down }.focusable()) }
            }
        }
        compose.waitForIdle()
    }

    private fun press(first: Key, second: Key? = null, third: Key? = null, fourth: Key? = null) = listOfNotNull(first, second, third, fourth).forEach {
        compose.onNode(isFocused()).performKeyInput { pressKey(it) }
        compose.waitForIdle()
    }

    @Test
    fun `the pause screen says what is on and how far it is`() {
        show()
        listOf("S3: E9 “Fire Pink”", "56:10", "06:42", "English", "Subtitles off").forEach { compose.onNodeWithText(it).assertExists() }
        press(Key.DirectionCenter)
        assertEquals(listOf("play"), done)
    }

    @Test
    fun `the remote reaches the bar, the choices, the thumbs and the ways out`() {
        show()
        press(Key.DirectionRight)
        compose.onNodeWithTag("bar").assertIsFocused()
        press(Key.DirectionDown, Key.DirectionCenter, Key.DirectionRight, Key.DirectionCenter)
        assertEquals(listOf("English", "Subtitles off"), done)
        press(Key.DirectionUp, Key.DirectionUp, Key.DirectionCenter)
        assertEquals(ScoutRating.entries.first(), rating)
        press(Key.DirectionCenter)
        assertNull(rating)
        press(Key.DirectionUp, Key.DirectionLeft)
        compose.onNodeWithContentDescription("Back").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals("back", done.last())
    }

    @Test
    fun `without ratings Up leads straight to the ways out`() {
        show(rates = false)
        press(Key.DirectionUp, Key.DirectionCenter)
        assertEquals(listOf("restart"), done)
    }

    @Test
    fun `it shows only while the viewer has paused something with a timeline`() {
        assertTrue(showsPauseScreen(playing = false, bufferingToPlay = false, live = false, ended = false))
        assertFalse(showsPauseScreen(playing = true, bufferingToPlay = false, live = false, ended = false))
        assertFalse(showsPauseScreen(playing = false, bufferingToPlay = true, live = false, ended = false))
        assertFalse(showsPauseScreen(playing = false, bufferingToPlay = false, live = true, ended = false))
        assertFalse(showsPauseScreen(playing = false, bufferingToPlay = false, live = false, ended = true))
    }

    @Test
    fun `the audio is called by its language, else by its own name`() {
        assertEquals("ENG", pauseAudioLabel(TrackInfo(index = 0, name = "Stereo", language = "eng"), String::uppercase))
        assertEquals("Stereo", pauseAudioLabel(TrackInfo(index = 0, name = "Stereo", language = "und"), String::uppercase))
        assertNull(pauseAudioLabel(null, String::uppercase))
    }
}
