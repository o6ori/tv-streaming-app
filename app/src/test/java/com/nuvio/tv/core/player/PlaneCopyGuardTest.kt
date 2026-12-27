package com.nuvio.tv.core.player

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PlaneCopyGuardTest {
    private val app = RuntimeEnvironment.getApplication()

    @Test
    fun `copies are only taken between begin and end`() = runBlocking {
        assertFalse(PlaneCopyGuard.allowed())
        repeat(4) {
            PlaneCopyGuard.begin(app)
            assertTrue(PlaneCopyGuard.allowed())
            PlaneCopyGuard.end(app)
            assertFalse(PlaneCopyGuard.allowed())
        }
    }

    @Test
    fun `a box where the app went away twice while copying takes no more`() = runBlocking {
        repeat(2) {
            PlaneCopyGuard.begin(app)
            assertTrue(PlaneCopyGuard.allowed())
        }
        repeat(2) {
            PlaneCopyGuard.begin(app)
            assertFalse(PlaneCopyGuard.allowed())
            PlaneCopyGuard.end(app)
        }
    }

    @Test
    fun `a new version tries again`() {
        assertFalse(PlaneCopyGuard.mayCopy(left = 2, leftBy = 10, version = 10))
        assertTrue(PlaneCopyGuard.mayCopy(left = 2, leftBy = 10, version = 11))
    }
}
