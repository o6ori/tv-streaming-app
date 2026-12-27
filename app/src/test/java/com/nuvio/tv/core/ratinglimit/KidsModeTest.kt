package com.nuvio.tv.core.ratinglimit

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ProfileLockStateDataStore
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.UserProfile
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class KidsModeTest {
    private val parent = UserProfile(1, "Alex", "#fff")
    private val active = MutableStateFlow(2)
    private val profiles = mockk<ProfileManager> {
        every { this@mockk.profiles } returns MutableStateFlow(listOf(parent, UserProfile(2, "Kid", "#fff")))
        every { activeProfileId } returns active
    }
    private val hasPin = MutableStateFlow(mapOf(1 to true))
    private val locks = mockk<ProfileLockStateDataStore> { every { pinEnabled } returns hasPin }
    private var now = 1_000_000L
    private val clock = mockk<KidsLock.Clock> { every { now() } answers { this@KidsModeTest.now } }

    private fun gate(limit: RatingLimit?) = mockk<RatingLimitGate> { every { activeLimit() } returns limit }

    private fun title(id: String) = mockk<MetaPreview> { every { this@mockk.id } returns id; every { apiType } returns "movie" }

    @Test
    fun `a kids row holds only titles known to fit`() = runBlocking {
        val titles = listOf(title("tt1"), title("tt2"))
        val row = mockk<CatalogRow>(relaxed = true) { every { items } returns titles; every { apiType } returns "movie" }
        val kids = gate(RatingLimit.KIDS)
        coEvery { kids.keepFitting(RatingLimit.KIDS, any<List<MetaPreview>>(), false, any()) } returns titles.take(1)
        rowForKids(kids, row)
        coVerify(exactly = 1) { kids.keepFitting(RatingLimit.KIDS, titles, false, any()) }
        assertSame("other limits only guard playing", row, rowForKids(gate(RatingLimit.PG), row))
        assertSame(row, rowForKids(gate(null), row))
        assertEquals(false, RatingLimit.KIDS.allows(null))
        assertEquals(true, RatingLimit.KIDS.allows(ratingRank("PG")))
        assertEquals(false, RatingLimit.KIDS.allows(ratingRank("PG-13")))
    }

    @Test
    fun `settings ask for the main profile's PIN, once per visit`() = runBlocking {
        val lock = KidsLock(gate(RatingLimit.KIDS), profiles, locks, clock)
        assertEquals(parent, lock.owner())
        lock.open()
        lock.entered()
        now += 10 * 60_000L
        assertNull("still in settings", lock.owner())
        lock.left()
        now += 30_000L
        assertNull(lock.owner())
        now += 40_000L
        assertEquals(parent, lock.owner())
    }

    @Test
    fun `the PIN of one visit does not open another profile's settings`() = runBlocking {
        val lock = KidsLock(gate(RatingLimit.KIDS), profiles, locks, clock)
        lock.open()
        active.value = 3
        assertEquals(parent, lock.owner())
    }

    @Test
    fun `nothing is asked on other profiles, or when there is no PIN`() = runBlocking {
        assertNull(KidsLock(gate(null), profiles, locks, clock).owner())
        assertNull(KidsLock(gate(RatingLimit.TEEN), profiles, locks, clock).owner())
        hasPin.value = emptyMap()
        assertNull(KidsLock(gate(RatingLimit.KIDS), profiles, locks, clock).owner())
    }
}
