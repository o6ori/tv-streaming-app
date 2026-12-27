package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.AudioDelayRouteDataStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SyncTestDelayTest {
    private val hdmi = AudioOutputRoute(key = "hdmi", label = "HDMI", isBluetooth = false)
    private val routes = mockk<AudioDelayRouteDataStore>(relaxed = true)

    @Test fun `steps by 25 ms and stops at half a second either way`() {
        assertEquals(25, syncTestStep(0, later = true))
        assertEquals(-25, syncTestStep(0, later = false))
        assertEquals(500, syncTestStep(500, later = true))
        assertEquals(-500, syncTestStep(-490, later = false))
    }

    @Test fun `starts at what the player uses for this output`() = runTest {
        coEvery { routes.loadDelayMs(any()) } returns null
        coEvery { routes.loadDelayMs("hdmi") } returns 100
        assertEquals(100, loadSyncTestDelay(routes, hdmi))
        coEvery { routes.loadDelayMs("hdmi|pcm") } returns 50
        assertEquals(50, loadSyncTestDelay(routes, hdmi))
        coEvery { routes.loadDelayMs("hdmi|pcm") } returns 4000
        assertEquals(500, loadSyncTestDelay(routes, hdmi))
        assertEquals(0, loadSyncTestDelay(routes, null))
    }

    @Test fun `saves for the output, so the player and its other sound formats start from it`() = runTest {
        saveSyncTestDelay(routes, hdmi, -75)
        coVerify(exactly = 1) { routes.saveDelayMs("hdmi", -75, "hdmi|pcm", emptyMap()) }
    }
}
