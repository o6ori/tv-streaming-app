package com.nuvio.tv.ui.screens.player

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.tv.core.party.PartyPlayerRule
import com.nuvio.tv.core.party.PartyRuntime
import com.nuvio.tv.core.party.PartySession
import com.nuvio.tv.core.party.PartyState
import com.nuvio.tv.core.party.PartyStatus
import com.nuvio.tv.data.local.InternalPlayerEngine
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app stopping a film by itself on one TV is not a pause for everyone else. */
class PartyAutomaticStopsTest {
    private val partyState = MutableStateFlow(PartyState(status = PartyStatus.ACTIVE))
    private val party = mockk<PartySession>(relaxed = true) {
        every { leaveParty() } answers { partyState.value = PartyState() }
    }
    private val runtime = mockk<PartyRuntime>(relaxed = true) {
        every { state } returns partyState
        every { this@mockk.party } returns this@PartyAutomaticStopsTest.party
    }
    private val controller = mockk<PlayerRuntimeController>(relaxed = true)
    private val bridge = PartyPlayerBridge(controller, runtime)

    init {
        var playWhenReady = true
        val exo = mockk<ExoPlayer>(relaxed = true) {
            every { this@mockk.playWhenReady } answers { playWhenReady }
            every { pause() } answers { playWhenReady = false }
            every { playbackState } returns Player.STATE_READY
        }
        var outside = false
        every { controller.pausedFromOutside } answers { outside }
        every { controller.pausedFromOutside = any() } answers { outside = firstArg() }
        every { controller.isInBackground } returns false
        every { controller._exoPlayer } returns exo
        every { controller.currentInternalPlayerEngine } returns InternalPlayerEngine.EXOPLAYER
        every { controller._uiState } returns MutableStateFlow(PlayerUiState())
        every { controller.partyBridge } returns bridge
    }

    @Test
    fun `asking whether anyone still watches counts as away`() {
        assertFalse(bridge.isAway)
        controller.pauseForStillWatchingPrompt()
        assertTrue(bridge.isAway)
        verify { party.tick() }
    }

    @Test
    fun `the sleep timer leaves the party to the others`() {
        controller.stopForSleep()
        verify(exactly = 1) { party.leaveParty() }
        verify(exactly = 0) { party.tick() }
    }

    @Test
    fun `nothing is skipped by itself in a party`() {
        assertTrue(PartyPlayerRule.skipsByItself(inParty = false))
        assertFalse(PartyPlayerRule.skipsByItself(inParty = true))
    }
}
