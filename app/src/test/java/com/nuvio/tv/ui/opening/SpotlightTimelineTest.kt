package com.nuvio.tv.ui.opening

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotlightTimelineTest {
    @Test
    fun theShowWaitsWithTheLightsOnTheNameUntilItMayOpen() {
        assertEquals(1f, SpotlightTimeline.clock(1f, 0f))
        assertEquals(SpotlightTimeline.Hold, SpotlightTimeline.clock(30f, 0f))
        assertEquals(SpotlightTimeline.Hold + 0.1f, SpotlightTimeline.clock(30f, 0.1f))
    }

    @Test
    fun itNeverOpensBeforeTheLightsHaveMet() {
        assertEquals(1_000 + 1_900L, SpotlightTimeline.opensAtMs(1_000, 1_200))
        assertEquals(5_000L, SpotlightTimeline.opensAtMs(1_000, 5_000))
    }

    @Test
    fun bothLightsEndInTheMiddle() {
        for (light in 0..1) {
            val spot = SpotlightTimeline.spot(light, SpotlightTimeline.Hold)
            assertEquals(960f, spot.x, 1f)
            assertEquals(540f, spot.y, 1f)
        }
    }

    @Test
    fun theLightsMoveWithoutJumps() {
        for (light in 0..1) {
            var last = SpotlightTimeline.spot(light, 0f)
            var t = 0f
            while (t < 2.8f) {
                t += 1f / 60
                val next = SpotlightTimeline.spot(light, t)
                assertTrue("at $t", kotlin.math.hypot(next.x - last.x, next.y - last.y) < 90f)
                last = next
            }
        }
    }

    @Test
    fun nothingIsLeftOfItAtTheEnd() {
        val end = SpotlightTimeline.Hold + SpotlightTimeline.Opening
        assertEquals(1f, SpotlightTimeline.open(end))
        assertEquals(0f, SpotlightTimeline.lights(end))
        assertEquals(0f, SpotlightTimeline.name(end))
        assertTrue(SpotlightTimeline.openRadius(1f) * 0.7f > kotlin.math.hypot(960f, 540f))
    }
}
