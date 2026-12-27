package com.nuvio.tv.core.player

import android.os.HandlerThread
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class TrailerPlayerPoolIdleTest {
    private val playback = HandlerThread("playback").apply { start() }
    private val player = mockk<ExoPlayer>(relaxed = true) { every { playbackLooper } returns playback.looper }
    private val settings = mockk<PlayerSettingsDataStore> { every { nuvioPerformanceModeEnabled } returns flowOf(false) }
    private val pool = TrailerPlayerPool(mockk(relaxed = true), settings, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)).also {
        TrailerPlayerPool::class.java.getDeclaredField("_player").apply { isAccessible = true }.set(it, player)
    }

    @After fun tearDown() { playback.quit() }

    private fun settle() {
        shadowOf(playback.looper).idle()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun `the player is idle only after its own thread has worked off the stop`() {
        val screen = Any()
        assertTrue(pool.idle.value)
        pool.acquire(screen)
        assertFalse(pool.idle.value)
        shadowOf(playback.looper).pause()
        pool.stop(screen)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("the decoder may still be open", pool.idle.value)
        settle()
        assertTrue(pool.idle.value)
    }

    @Test fun `a new trailer keeps the player busy through the old stop`() {
        val first = Any()
        val second = Any()
        pool.acquire(first)
        shadowOf(playback.looper).pause()
        pool.stop(first)
        pool.acquire(second)
        settle()
        assertFalse(pool.idle.value)
        pool.stop(second)
        settle()
        assertTrue(pool.idle.value)
    }

    @Test fun `a player given up is idle`() {
        pool.acquire(Any())
        pool.yield()
        assertTrue(pool.idle.value)
    }
}
