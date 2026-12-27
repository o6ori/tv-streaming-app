package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.PlayerControlAction
import com.nuvio.tv.data.local.PlayerControlLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPausedDeckTest {
    private val all = PlayerControlAction.offered()
    private val simple = PlayerControlLayout.effective(null, v2 = true)

    @Test
    fun `the player starts without the statistics and more buttons, and what is behind more stays away`() {
        val shown = simple.focusOrder(playerControlDeckAvailable(simple, all, moreExpanded = false))
        assertFalse(PlayerControlAction.STATS in shown)
        assertFalse(PlayerControlAction.MORE in shown)
        assertFalse(PlayerControlAction.SPEED in shown)
        assertTrue(shown.containsAll(listOf(PlayerControlAction.PLAY_PAUSE, PlayerControlAction.AUDIO, PlayerControlAction.SUBTITLES, PlayerControlAction.SOURCES)))
    }

    @Test
    fun `buttons the viewer has chosen themselves stay as they were chosen`() {
        val own = PlayerControlLayout.original(true)
        assertEquals(own, PlayerControlLayout.effective(own, v2 = true))
        assertTrue(PlayerControlAction.STATS in pausedChoices(own, all))
    }

    @Test
    fun `the pause screen has the other buttons as words, without those in a place of their own`() {
        val choices = pausedChoices(simple, all)
        assertTrue(choices.containsAll(listOf(PlayerControlAction.EPISODES, PlayerControlAction.AUDIO, PlayerControlAction.SUBTITLES)))
        assertTrue(choices.none { it == PlayerControlAction.PLAY_PAUSE || it == PlayerControlAction.RESTART || it == PlayerControlAction.NEXT_EPISODE || it == PlayerControlAction.SPEED })
    }

    @Test
    fun `the remote comes back to the choice it left, else to Play`() {
        val choices = pausedChoices(simple, all)
        assertEquals(PlayerControlAction.AUDIO, pausedLanding(PlayerControlAction.AUDIO, choices, next = false))
        assertEquals(PlayerControlAction.PLAY_PAUSE, pausedLanding(PlayerControlAction.NEXT_EPISODE, choices, next = false))
        assertEquals(PlayerControlAction.PLAY_PAUSE, pausedLanding(PlayerControlAction.STATS, choices, next = true))
        assertEquals(PlayerControlAction.PLAY_PAUSE, pausedLanding(null, choices, next = true))
    }

    @Test
    fun `it stands in only for a paused film with a timeline`() {
        assertTrue(PlayerUiState(isPlaying = false).showsPausedDeck(hasTimeline = true))
        assertFalse(PlayerUiState(isPlaying = true).showsPausedDeck(hasTimeline = true))
        assertFalse(PlayerUiState(isPlaying = false).showsPausedDeck(hasTimeline = false))
        assertFalse(PlayerUiState(isPlaying = false, showMoreDialog = true).showsPausedDeck(hasTimeline = true))
    }
}
