package com.nuvio.tv.ui.screens.sports

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.core.sports.LiveLink
import com.nuvio.tv.core.sports.LiveRequest
import com.nuvio.tv.core.sports.MultiviewSupport
import com.nuvio.tv.core.sports.TwoGamesController
import com.nuvio.tv.core.sports.TwoGamesLayout
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land", application = android.app.Application::class)
class TwoGamesPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val made = mutableListOf<FakeGame>()
    private lateinit var controller: TwoGamesController
    private var left = 0
    private fun show(support: MultiviewSupport) {
        controller = TwoGamesController(support)
        val requests = listOf("Bills", "Lakers").map { LiveRequest(it, listOf(LiveLink("https://k3y/$it", it))) }
        val players = TwoGamesPlayers(requests, controller) { index, trouble -> FakeGame(index, trouble, mutableListOf()).also(made::add) }
        compose.setContent { NuvioTheme { back = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher; TwoGamesPage(requests.map { it.title }, controller, players, onLeave = { left++ }) } }
        compose.waitForIdle()
    }

    private lateinit var back: OnBackPressedDispatcher
    private fun goBack() {
        compose.runOnUiThread { back.onBackPressed() }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }
    private val now get() = controller.state.value

    @Test
    fun `moving to a game is hearing it, OK makes it large, Back returns to both and then leaves`() {
        show(MultiviewSupport.TWO)
        assertEquals(0, now.heard)
        press(Key.DirectionRight)
        assertEquals(1, now.heard)
        press(Key.DirectionCenter)
        assertEquals(1, now.full)
        goBack()
        assertEquals(null, now.full)
        assertEquals(1, now.heard)
        assertEquals(0, left)
        goBack()
        assertEquals(1, left)
    }

    @Test
    fun `the buttons below change the layout and close a game`() {
        show(MultiviewSupport.TWO)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(TwoGamesLayout.LARGE_AND_SMALL, now.layout)
        compose.onNodeWithText("Side by side").assertExists()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(1, now.large)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals("the one that is heard is closed", setOf(0), now.open)
        goBack()
        assertEquals(1, left)
    }

    @Test
    fun `Down from either game lands on the layout, never on closing one`() {
        show(MultiviewSupport.TWO)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(setOf(0, 1), now.open)
        assertEquals(TwoGamesLayout.LARGE_AND_SMALL, now.layout)
        assertEquals("the one that is heard is the large one", 1, now.large)
    }

    @Test
    fun `one at a time, OK shows the other game and no layout is offered`() {
        show(MultiviewSupport.SWITCH_ONLY)
        compose.onNodeWithText("Side by side").assertDoesNotExist()
        compose.onNodeWithText("Large and small").assertDoesNotExist()
        press(Key.DirectionCenter)
        assertEquals(1, now.heard)
        compose.onNodeWithText("Lakers", substring = true).assertExists()
        press(Key.DirectionLeft)
        assertEquals(0, now.heard)
        goBack()
        assertEquals(1, left)
    }

    @Test
    fun `a game without a link that plays says so and OK tries again`() {
        show(MultiviewSupport.TWO)
        compose.runOnIdle { made[0].trouble(GameTrouble.LINK) }
        compose.waitForIdle()
        compose.onNodeWithText("None of the links plays right now. Press OK to try again.").assertExists()
        val before = made.size
        press(Key.DirectionCenter)
        assertEquals(before + 1, made.size)
        assertEquals(null, now.full)
    }

    @Test
    fun `a lost second picture is said, and leaving lets every player go`() {
        show(MultiviewSupport.TWO)
        compose.runOnIdle { made[1].trouble(GameTrouble.DECODER) }
        compose.waitForIdle()
        compose.onNodeWithText("This TV can only play one game at a time.", substring = true).assertExists()
        assertFalse(made[0].released)
        assertTrue(made[1].released)
    }
}
