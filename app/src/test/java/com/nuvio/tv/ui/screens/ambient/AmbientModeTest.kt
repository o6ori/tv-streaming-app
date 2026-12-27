package com.nuvio.tv.ui.screens.ambient

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.AmbientModeDataStore
import com.nuvio.tv.domain.model.AmbientModeSettings
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.navigation.Screen
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class AmbientModeTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val profile = MutableStateFlow(1)
    private val person = MutableStateFlow<UserProfile?>(mockk { every { isPrimary } returns true })
    private val settings = MutableStateFlow(AmbientModeSettings(enabled = true))
    private val suggested = MutableStateFlow(false)
    private val profiles = mockk<ProfileManager> {
        every { activeProfileId } returns profile
        every { activeProfile } answers { person.value }
    }
    private val store = mockk<AmbientModeDataStore>(relaxed = true) {
        every { settings } returns this@AmbientModeTest.settings
        every { suggested } returns this@AmbientModeTest.suggested
    }
    private val loader = mockk<AmbientSlideLoader>()

    @Before fun before() = Dispatchers.setMain(dispatcher)
    @After fun after() = Dispatchers.resetMain()

    @Test
    fun `it never starts over a film, a trailer, the profiles or the phone page`() {
        fun may(route: String? = Screen.Home.route, player: Boolean = false, playing: Boolean = false, trailer: Boolean = false, choosing: Boolean = false) =
            ambientMayStart(route, player, playing, trailer, choosing)
        assertTrue(may())
        assertFalse(may(player = true))
        assertFalse(may(playing = true))
        assertFalse(may(trailer = true))
        assertFalse(may(choosing = true))
        assertFalse(may(route = Screen.PhoneSetup.route))
    }

    @Test
    fun `another profile never sees the pictures chosen for the last one`() = runTest(dispatcher) {
        coEvery { loader.load(any()) } answers { listOf(AmbientSlide("p${profile.value}", "", "", null, emptyList())) }
        val model = AmbientModeViewModel(store, loader, profiles)
        advanceTimeBy(20_001)
        assertEquals(listOf("p1"), model.slides.value.map { it.id })
        coEvery { loader.load(any()) } returns emptyList()
        profile.value = 2
        model.onShown()
        assertTrue(model.slides.value.isEmpty())
    }
}
