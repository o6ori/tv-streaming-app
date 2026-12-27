package com.nuvio.tv.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LetterboxTrackerTest {
    @Test
    fun `bars that stay are cut away after four looks`() {
        val tracker = LetterboxTracker()
        val answers = List(4) { tracker.onSample(.12f) }
        assertEquals(listOf(null, null, null), answers.take(3))
        assertTrue(answers.last()!! > 1.2f)
    }

    @Test
    fun `a picture without bars is believed after ten seconds, not after a logo at the start`() {
        val tracker = LetterboxTracker()
        val looks = (10_000 / LetterboxDetector.SAMPLE_INTERVAL_MS).toInt()
        repeat(looks - 1) { assertEquals(null, tracker.onSample(0f)) }
        assertEquals(1f, tracker.onSample(0f))
    }

    @Test
    fun `a full logo before a film with bars does not hide the bars`() {
        val tracker = LetterboxTracker()
        repeat(12) { tracker.onSample(0f) }
        assertTrue(List(4) { tracker.onSample(.12f) }.last()!! > 1.2f)
    }
}
