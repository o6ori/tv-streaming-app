package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.sports.LiveLink
import com.nuvio.tv.core.sports.LiveRequest
import com.nuvio.tv.core.sports.LiveRequests
import com.nuvio.tv.data.local.PlayerControlAction
import com.nuvio.tv.ui.screens.player.LiveStallWatch.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveStreamTest {
    private val watch = LiveStallWatch()

    /** One look a second, from [from] to [to]; the first second at which it said [verdict]. */
    private fun firstTime(verdict: Verdict, from: Int, to: Int, url: String = "a", moves: Boolean = false, should: Boolean = true, another: Boolean = true) =
        (from..to).firstOrNull { s -> watch.tick(s * 1_000L, url, if (moves) s * 1_000L else 5L, should, another) == verdict }

    @Test
    fun `a picture that stands still moves on after 12 seconds`() = assertEquals(12, firstTime(Verdict.STALLED, 0, 60))

    @Test
    fun `the last link gets longer`() = assertEquals(30, firstTime(Verdict.STALLED, 0, 60, another = false))

    @Test
    fun `a pause is no standstill, and the time after it counts from its end`() {
        assertNull(firstTime(Verdict.STALLED, 0, 100, should = false))
        assertEquals(112, firstTime(Verdict.STALLED, 101, 200))
    }

    @Test
    fun `a new link starts afresh`() {
        assertNull(firstTime(Verdict.STALLED, 0, 11))
        assertEquals(24, firstTime(Verdict.STALLED, 12, 60, url = "b"))
    }

    @Test
    fun `two good minutes count as healthy, not two minutes with stops in them`() {
        assertEquals(120, firstTime(Verdict.HEALTHY, 0, 200, moves = true))
        firstTime(Verdict.STALLED, 201, 206)
        assertEquals(326, firstTime(Verdict.HEALTHY, 207, 500, moves = true))
    }

    @Test
    fun `links are taken in order and each only once`() {
        val request = LiveRequest("Game", listOf(LiveLink("1", "HD"), LiveLink("2", "SD", mapOf("Referer" to "r")), LiveLink("3", "Last")))
        val second = nextLiveLink(request, "1", setOf("1"))
        assertEquals("2", second?.url)
        assertEquals(mapOf("Referer" to "r"), second?.behaviorHints?.proxyHeaders?.request)
        assertEquals("3", nextLiveLink(request, "2", setOf("1", "2"))?.url)
        assertNull(nextLiveLink(request, "3", setOf("1", "2", "3")))
        assertNull(nextLiveLink(null, "1", emptySet()))
    }

    @Test
    fun `a player only goes on with what it was opened for`() {
        LiveRequests.open(LiveRequest("Game", listOf(LiveLink("https://k3y/1", "HD"))))
        assertEquals("Game", LiveRequests.startingWith("https://k3y/1")?.title)
        assertNull(LiveRequests.startingWith("https://other"))
        assertFalse(LiveLink("https://k3y/1", "HD").toString().contains("k3y"))
    }

    @Test
    fun `sports is live whatever the address, tv is still a series`() {
        assertTrue(LivePlaybackUiPolicy.isLiveContentType(LiveRequests.TYPE))
        assertFalse(LivePlaybackUiPolicy.isLiveContentType("tv"))
    }

    @Test
    fun `behind means more than 15 seconds and only where the live point is known`() {
        assertFalse(LivePlaybackUiPolicy.isBehindLive(100_000, 85_000))
        assertTrue(LivePlaybackUiPolicy.isBehindLive(100_000, 84_999))
        assertFalse(LivePlaybackUiPolicy.isBehindLive(null, 0))
    }

    @Test
    fun `live has no speed, and a way back only when it is behind`() {
        fun offered(behind: Boolean) = playerControlAvailability(
            PlayerUiState(), PlaybackTimelineState(duration = 60_000, isLive = true, behindLive = behind), nativeVideoSelected = false
        )
        assertFalse(PlayerControlAction.SPEED in offered(false))
        assertFalse(PlayerControlAction.RESTART in offered(false))
        assertTrue(PlayerControlAction.RESTART in offered(true))
        assertTrue(PlayerControlAction.PLAY_PAUSE in offered(false))
    }
}
