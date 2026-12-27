package com.nuvio.tv.core.sports

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.ratinglimit.KidsLock
import com.nuvio.tv.core.ratinglimit.RatingLimit
import com.nuvio.tv.core.ratinglimit.RatingLimitGate
import com.nuvio.tv.data.local.ProfileLockStateDataStore
import com.nuvio.tv.domain.model.UserProfile
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsMenuTest {
    private val all = MutableStateFlow<List<SportsLink>>(emptyList())
    private val links = mockk<SportsLinks> { every { all } returns this@SportsMenuTest.all }
    private val profiles = mockk<ProfileManager> {
        every { this@mockk.profiles } returns MutableStateFlow(listOf(UserProfile(1, "Main", "#fff"), UserProfile(2, "Kid", "#fff")))
        every { activeProfileId } returns MutableStateFlow(2)
    }
    private val pins = MutableStateFlow(emptyMap<Int, Boolean>())
    private val locks = mockk<ProfileLockStateDataStore> { every { pinEnabled } returns pins }
    private val hasKey = MutableStateFlow(false)
    private val scores = mockk<ScoreSettings> { every { this@mockk.hasKey } returns this@SportsMenuTest.hasKey }
    private var limit: RatingLimit? = null
    private val gate = mockk<RatingLimitGate> {
        every { activeLimit() } answers { limit }
        every { limits } returns MutableStateFlow(emptyMap())
    }

    private fun shown() = runBlocking { SportsMenu(links, profiles, gate, locks, KidsLock(gate, profiles, locks, mockk()), scores).shown.first() }

    @Test
    fun `it is there only once there is a link`() {
        assertFalse(shown())
        all.value = listOf(SportsLink.Direct("https://v", "v"))
        assertTrue(shown())
    }

    @Test
    fun `a key for games is enough too`() {
        hasKey.value = true
        assertTrue(shown())
    }

    @Test
    fun `a kids profile sees it only behind a PIN`() {
        all.value = listOf(SportsLink.Direct("https://v", "v"))
        limit = RatingLimit.KIDS
        assertFalse(shown())
        pins.value = mapOf(1 to true)
        assertTrue(shown())
    }
}
