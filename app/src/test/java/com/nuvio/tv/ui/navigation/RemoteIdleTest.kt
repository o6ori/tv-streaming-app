package com.nuvio.tv.ui.navigation

import java.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowSystemClock

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RemoteIdleTest {
    @Test
    fun `work that nobody waits for holds off until the remote is still`() = runTest {
        RemoteIdle.onKey()
        val waiting = launch { RemoteIdle.await(3_000L) }
        fun pass(ms: Long) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
            advanceTimeBy(ms + 1)
        }

        pass(2_000L)
        assertFalse(waiting.isCompleted)
        RemoteIdle.onKey()
        pass(2_000L)
        assertFalse("a press starts the wait again", waiting.isCompleted)
        pass(1_000L)
        assertTrue(waiting.isCompleted)
    }
}
