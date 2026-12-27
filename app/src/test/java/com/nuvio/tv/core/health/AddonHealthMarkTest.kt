package com.nuvio.tv.core.health

import org.junit.Assert.assertEquals
import org.junit.Test

class AddonHealthMarkTest {
    private fun after(vararg outcomes: HealthOutcome, latencyMs: Long = 300L): AddonHealthLevel {
        val record = outcomes.foldIndexed(HealthRecord()) { i, record, outcome ->
            AddonHealthModel.applySample(record, HealthSample(1_000L + i, outcome, latencyMs))
        }
        return AddonHealthModel.deriveLevel(record, 2_000L)
    }

    @Test
    fun `no results does not count against a source`() {
        assertEquals(AddonHealthLevel.HEALTHY, after(HealthOutcome.EMPTY, HealthOutcome.EMPTY, HealthOutcome.EMPTY))
    }

    @Test
    fun `refusals and timeouts reach the mark`() {
        assertEquals(AddonHealthLevel.DEGRADED, after(HealthOutcome.SUCCESS, HealthOutcome.FAILURE))
        assertEquals(AddonHealthLevel.DOWN, after(HealthOutcome.FAILURE, HealthOutcome.FAILURE))
        assertEquals(AddonHealthLevel.DEGRADED, after(HealthOutcome.SUCCESS, latencyMs = 9_000L))
    }
}
