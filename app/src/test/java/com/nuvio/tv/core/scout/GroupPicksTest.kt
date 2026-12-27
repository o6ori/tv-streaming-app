package com.nuvio.tv.core.scout

import com.nuvio.tv.core.ratinglimit.RatingLimit
import com.nuvio.tv.core.ratinglimit.RatingLimitGate
import com.nuvio.tv.domain.model.ScoutExclusions
import com.nuvio.tv.domain.model.ScoutPick
import com.nuvio.tv.domain.model.ScoutPool
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What should we watch tonight, for more than one person. */
class GroupPicksTest {
    private fun pick(id: Int, seed: String? = null) = ScoutPick(tmdbId = id, tv = false, name = "Film $id", rating = 7f, seedName = seed)
    private fun pool(vararg picks: ScoutPick) = ScoutPool(picked = picks.toList())

    @Test
    fun `a title one person hid or watched is left out for both`() {
        val mine = pool(pick(1), pick(2), pick(3))
        val theirs = ScoutGroupMember(pool(pick(2), pick(4)), ScoutExclusions(tmdbKeys = setOf("movie:2")))
        val shown = scoutOrderPicks(scoutGroupCandidates(mine, listOf(theirs)), mine, ScoutExclusions(tmdbKeys = setOf("movie:4")), 1, listOf(theirs))
        assertEquals(setOf(1, 3), shown.map { it.tmdbId }.toSet())
    }

    @Test
    fun `the other person's picks join without saying what they watched`() {
        val mine = pool(pick(1, seed = "Dune"), pick(2, seed = "Heat"))
        val secret = pick(3, seed = "Private film").copy(whyPerson = "Someone", whyLoved = true, whyKeyword = "secret", aiReason = "Because of last night")
        val theirs = ScoutGroupMember(pool(secret, pick(2, seed = "Private film")), ScoutExclusions())
        val shown = scoutOrderPicks(scoutGroupCandidates(mine, listOf(theirs)), mine, ScoutExclusions(), 1, listOf(theirs))
        assertEquals(mapOf(1 to "Dune", 2 to "Heat", 3 to null), shown.associate { it.tmdbId to it.seedName })
        val joined = shown.single { it.tmdbId == 3 }
        assertEquals(listOf(null, null, null, false), listOf(joined.whyPerson, joined.whyKeyword, joined.aiReason, joined.whyLoved))
    }

    @Test
    fun `alone, only one's own picks are there`() {
        assertEquals(listOf(pick(1, seed = "Dune")), scoutGroupCandidates(pool(pick(1, seed = "Dune")), emptyList()))
        assertEquals(emptyList<ScoutPick>(), scoutGroupCandidates(null, emptyList()))
    }

    @Test
    fun `the strictest age limit in the room counts`() = runBlocking {
        val gate = mockk<RatingLimitGate>()
        every { gate.activeLimit() } returns RatingLimit.TEEN
        every { gate.limitFor(2) } returns null
        every { gate.limitFor(3) } returns RatingLimit.KIDS
        assertEquals(RatingLimit.TEEN, scoutRowLimit(gate, family = false, others = setOf(2))!!.limit)
        assertEquals(RatingLimit.KIDS, scoutRowLimit(gate, family = false, others = setOf(2, 3))!!.limit)
        every { gate.activeLimit() } returns null
        assertEquals(RatingLimit.KIDS, scoutRowLimit(gate, family = false, others = setOf(3))!!.limit)
        assertNull(scoutRowLimit(gate, family = false, others = setOf(2)))
    }

    @Test
    fun `the reason names both sides`() {
        assertEquals(ScoutWhy.SuitsBoth, scoutWhy(pick(1, seed = "Dune"), null, suitsEveryone = true, people = 2))
        assertEquals(ScoutWhy.SuitsEveryone, scoutWhy(pick(1), null, suitsEveryone = true, people = 3))
        assertEquals(ScoutWhy.Close("Dune", liked = false), scoutWhy(pick(1, seed = "Dune"), null, suitsEveryone = false, people = 2))
    }
}
