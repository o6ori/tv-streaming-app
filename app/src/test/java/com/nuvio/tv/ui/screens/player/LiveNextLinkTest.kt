package com.nuvio.tv.ui.screens.player

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.sports.LiveLink
import com.nuvio.tv.core.sports.LiveRequest
import com.nuvio.tv.core.sports.LiveRequests
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.Runs
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A link that gives up hands over to the next one of the same game. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LiveNextLinkTest {
    private val ui = MutableStateFlow(PlayerUiState())
    private val dead = mutableSetOf<String>()
    private var now = "https://v/1"
    private val controller = mockk<PlayerRuntimeController>(relaxed = true)

    @Before
    fun open() {
        mockkStatic("com.nuvio.tv.ui.screens.player.PlayerRuntimeControllerStreamsKt")
        mockkStatic("com.nuvio.tv.ui.screens.player.PlayerRuntimeControllerLifecycleKt")
        every { controller.context } returns ApplicationProvider.getApplicationContext<Context>()
        every { controller._uiState } returns ui
        every { controller.contentType } returns LiveRequests.TYPE
        every { controller.navigationArgs.streamUrl } returns "https://v/1"
        every { controller.currentStreamUrl } answers { now }
        every { controller.deadSourceStreamUrls } returns dead
        every { controller.errorRetryJob } returns null
        every { controller.debridResolveJob } returns null
        every { controller.heldFailoverCard } returns null
        every { controller.scope } returns CoroutineScope(Dispatchers.Unconfined)
        every { controller.releasePlayer(flushPlaybackState = any()) } just Runs
        every { controller.switchToSourceStream(any(), automatic = any()) } answers { now = secondArg<com.nuvio.tv.domain.model.Stream>().url!! }
        LiveRequests.open(LiveRequest("Game", listOf(LiveLink("https://v/1", "HD"), LiveLink("https://v/2", "SD"))))
    }

    @After fun clear() = unmockkAll()

    @Test
    fun `the next link, and after the last one a plain message`() {
        controller.advanceToNextLiveLink()
        assertEquals("https://v/2", now)
        assertNull(ui.value.error)
        controller.advanceToNextLiveLink()
        assertEquals("https://v/2", now)
        assertEquals("None of the links for this work right now. Try again in a minute, or pick something else.", ui.value.error)
        verify(exactly = 1) { controller.switchToSourceStream(any(), automatic = true) }
    }
}
