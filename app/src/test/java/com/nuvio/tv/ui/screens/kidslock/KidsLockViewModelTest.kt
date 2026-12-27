package com.nuvio.tv.ui.screens.kidslock

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.ratinglimit.KidsLock
import com.nuvio.tv.core.ratinglimit.RatingLimit
import com.nuvio.tv.core.ratinglimit.RatingLimitGate
import com.nuvio.tv.core.sync.ProfileSyncService
import com.nuvio.tv.data.local.ProfileLockStateDataStore
import com.nuvio.tv.domain.model.UserProfile
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KidsLockViewModelTest {
    private var now = 1_000_000L
    private val parent = UserProfile(1, "Alex", "#fff")
    private val profiles = mockk<ProfileManager> {
        every { this@mockk.profiles } returns MutableStateFlow(listOf(parent, UserProfile(2, "Kid", "#fff")))
        every { activeProfileId } returns MutableStateFlow(2)
    }
    private val locks = mockk<ProfileLockStateDataStore> { every { pinEnabled } returns flowOf(mapOf(1 to true)) }
    private val clock = mockk<KidsLock.Clock> { every { now() } answers { this@KidsLockViewModelTest.now } }
    private val pins = mockk<ProfileSyncService> {
        coEvery { verifyProfilePin(1, "1234") } returns Result.success(mockk { every { unlocked } returns true })
    }

    private fun model(limit: RatingLimit?) = KidsLockViewModel(
        KidsLock(mockk<RatingLimitGate> { every { activeLimit() } returns limit }, profiles, locks, clock), pins, mockk(relaxed = true)
    )

    private suspend fun KidsLockViewModel.answer(): Boolean? = withTimeout(5_000) { state.first { it.open != null }.open }

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    /** The menu keeps a page's model and brings it back, so what it was told once must not hold for ever. */
    @Test
    fun `a page that comes back asks again once the minute is over`() = runBlocking {
        val model = model(RatingLimit.KIDS)
        model.shown()
        assertEquals(false, model.answer())
        model.submit("1234")
        withTimeout(5_000) { model.state.first { it.open == true } }
        now += 10 * 60_000L
        model.hidden()
        assertEquals("nothing of the page shows before the answer", null, model.state.value.open)
        now += 30_000L
        model.shown()
        assertEquals("still the same visit", true, model.answer())
        model.hidden()
        now += 61_000L
        model.shown()
        assertEquals(false, model.answer())
    }

    @Test
    fun `other profiles are never kept waiting`() {
        val model = model(null)
        assertEquals(true, model.state.value.open)
        model.shown()
        model.hidden()
        assertEquals(true, model.state.value.open)
    }
}
