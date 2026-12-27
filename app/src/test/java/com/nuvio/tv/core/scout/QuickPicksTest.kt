package com.nuvio.tv.core.scout

import com.nuvio.tv.core.scout.QuickPick.BEDTIME
import com.nuvio.tv.core.scout.QuickPick.SURPRISE
import com.nuvio.tv.core.scout.QuickPick.UNDER_100_MIN
import com.nuvio.tv.domain.model.ScoutPick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class QuickPicksTest {
    private fun film(id: Int, vararg genres: Int) = ScoutPick(tmdbId = id, tv = false, name = "Film $id", genres = genres.toList())
    private fun show(id: Int, vararg genres: Int) = ScoutPick(tmdbId = id, tv = true, name = "Show $id", genres = genres.toList())
    private fun lengths(vararg minutes: Pair<ScoutPick, Int?>) = minutes.associate { (pick, length) -> pick.key to ScoutPickDetail(minutes = length) }

    @Test
    fun `a film of 99 minutes is in, 100 is out and an unknown length is out`() {
        val details = lengths(film(1) to 99, film(2) to 100, film(3) to null, film(4) to 0, show(6) to 45)
        val picks = listOf(film(1), film(2), film(3), film(4), film(5), show(6))
        assertEquals(listOf(film(1)), quickPick(UNDER_100_MIN, picks, details, 1))
    }

    @Test
    fun `bedtime is an hour at most, without horror or thrillers`() {
        val calm = show(1, 35)
        val funnyPolice = show(2, 80, 35)
        val picks = listOf(calm, funnyPolice, show(3, 18), film(4, 27), film(5, 53, 35), show(6, 80), show(7, 9648), film(8, 16))
        val details = picks.associate { it.key to ScoutPickDetail(minutes = 30) } + lengths(show(3) to 61, calm to 60)
        assertEquals(listOf(calm, funnyPolice, film(8, 16)), quickPick(BEDTIME, picks, details, 1))
    }

    @Test
    fun `a surprise is one title and not the same one twice in a row`() {
        val picks = (1..7).map { film(it) }
        val shown = (1L..50L).map { quickPick(SURPRISE, picks.shuffled(), emptyMap(), it).single() }
        shown.zipWithNext().forEach { (before, after) -> assertNotEquals(before, after) }
        assertEquals(7, shown.toSet().size)
        assertEquals(listOf(film(1)), quickPick(SURPRISE, listOf(film(1)), emptyMap(), 9))
        assertEquals(emptyList<ScoutPick>(), quickPick(SURPRISE, emptyList(), emptyMap(), 9))
    }
}
