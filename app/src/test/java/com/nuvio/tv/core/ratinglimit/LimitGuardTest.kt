package com.nuvio.tv.core.ratinglimit

import com.nuvio.tv.domain.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LimitGuardTest {
    private val parent = UserProfile(1, "Alex", "#fff")
    private val kid = UserProfile(2, "Kid", "#fff")
    private val guest = UserProfile(3, "Guest", "#fff")
    private val all = listOf(parent, kid, guest)
    private val limits = mapOf(2 to RatingLimit.KIDS)

    @Test
    fun `deleting a limited profile takes the main PIN, whatever PIN it has itself`() {
        assertEquals(parent, LimitGuard.toDelete(kid, all, limits, mapOf(1 to true)))
        assertEquals(parent, LimitGuard.toDelete(kid, all, limits, mapOf(1 to true, 2 to true)))
        assertNull(LimitGuard.toDelete(guest, all, limits, mapOf(1 to true)))
        assertNull("no PIN to ask for", LimitGuard.toDelete(kid, all, limits, emptyMap()))
    }

    @Test
    fun `a new profile takes the main PIN also when no limit is left`() {
        assertEquals(parent, LimitGuard.toAdd(listOf(parent), mapOf(1 to true)))
        assertNull(LimitGuard.toAdd(all, mapOf(2 to true)))
    }
}
