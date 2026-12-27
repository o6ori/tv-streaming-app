package com.nuvio.tv.core.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TwoGamesControllerTest {
    private val two = TwoGamesController(MultiviewSupport.TWO)
    private val one = TwoGamesController(MultiviewSupport.SWITCH_ONLY)
    private val TwoGamesController.now get() = state.value
    private fun TwoGamesController.playing() = listOf(0, 1).filter(now::plays)

    @Test
    fun `both play and only one is heard`() {
        assertEquals(listOf(0, 1), two.playing())
        assertEquals(0, two.now.heard)
        two.hear(1)
        assertEquals(1, two.now.heard)
        assertEquals(listOf(0, 1), two.playing())
    }

    @Test
    fun `with two playing neither asks for more than 720p, a lone one has no limit`() {
        assertEquals(720, two.now.maxHeight(0))
        assertEquals(720, two.now.maxHeight(1))
        two.setLayout(TwoGamesLayout.LARGE_AND_SMALL)
        assertEquals(720, two.now.maxHeight(0))
        assertEquals(480, two.now.maxHeight(1))
        two.swap()
        assertEquals(1, two.now.large)
        assertEquals(1, two.now.heard)
        assertEquals(480, two.now.maxHeight(0))
        two.enlarge(0)
        assertNull(two.now.maxHeight(0))
    }

    @Test
    fun `full screen lets the other one's decoder go, and Back brings it again`() {
        two.enlarge(1)
        assertEquals(listOf(1), two.playing())
        assertEquals(1, two.now.heard)
        assertTrue(two.back())
        assertEquals(listOf(0, 1), two.playing())
        assertFalse("the next Back leaves the page", two.back())
    }

    @Test
    fun `a lost decoder keeps the other game, says so and leaves both within reach`() {
        two.hear(1)
        two.decoderLost(1)
        assertTrue(two.now.oneAtATime)
        assertTrue(two.now.lostSecond)
        assertEquals(listOf(0), two.playing())
        assertEquals(0, two.now.heard)
        two.swap()
        assertEquals(listOf(1), two.playing())
    }

    @Test
    fun `closing one leaves the other alone`() {
        two.close(0)
        assertEquals(listOf(1), two.playing())
        assertEquals(1, two.now.heard)
        two.swap()
        two.hear(0)
        assertEquals(listOf(1), two.playing())
        assertFalse(two.now.done)
        two.close(1)
        assertTrue(two.now.done)
    }

    @Test
    fun `where only one can play, a press shows the other and there are no layouts`() {
        assertEquals(listOf(0), one.playing())
        assertNull(one.now.maxHeight(0))
        one.setLayout(TwoGamesLayout.LARGE_AND_SMALL)
        assertEquals(TwoGamesLayout.SIDE_BY_SIDE, one.now.layout)
        one.swap()
        assertEquals(listOf(1), one.playing())
        assertEquals(1, one.now.heard)
        assertFalse(one.back())
    }
}
