package com.nuvio.tv.core.util

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The start swallows a failure here and builds the part again on the screen thread, so only a test would show one. */
@RunWith(RobolectricTestRunner::class)
class StartWarmUpTest {
    @Test fun `every part can be built off the screen thread, side by side`() {
        val app = RuntimeEnvironment.getApplication()
        val sides = Executors.newFixedThreadPool(4)
        try {
            listOf(StartWarmUp.networkParts(app), StartWarmUp.storeParts(app), StartWarmUp.syncParts(app), StartWarmUp.nextPageParts(app))
                .map { parts -> sides.submit(Callable { parts.map { it() } }) }
                .forEach { side -> side.get(60, TimeUnit.SECONDS).forEach { assertNotNull(it) } }
        } finally {
            sides.shutdownNow()
        }
    }
}
