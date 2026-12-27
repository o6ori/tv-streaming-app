package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.domain.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonRecapTest {
    private fun episode(season: Int, number: Int, about: String? = "Something happens.") =
        Video(id = "$season:$number", title = "Part $number", released = null, thumbnail = null, season = season, episode = number, overview = about)

    @Test
    fun `at season 3 it offers season 2, at season 1 nothing, and never the specials`() {
        val show = listOf(episode(0, 1), episode(1, 1), episode(2, 2), episode(2, 1), episode(3, 1))
        assertEquals(2, recapBefore(show, 3))
        assertEquals(1, recapBefore(show, 2))
        assertNull(recapBefore(show, 1))
        assertNull(recapBefore(show, 0))
        assertEquals(listOf(1, 2), seasonRecap(show, 2).map { it.episode })
        assertTrue(seasonRecap(show, 0).isEmpty())
    }

    @Test
    fun `with fewer than half described it offers nothing`() {
        val show = listOf(episode(1, 1), episode(1, 2, null), episode(1, 3, " "), episode(2, 1))
        assertNull(recapBefore(show, 2))
        assertEquals(1, recapBefore(show + episode(1, 4), 2))
        assertEquals(2, seasonRecap(show + episode(1, 4), 1).size)
    }

    @Test
    fun `a long description ends with a sentence, or a word when the first sentence is too long`() {
        val first = "He finds the letter and hides it. "
        val line = seasonRecap(listOf(episode(1, 1, first + "Then ${"very ".repeat(60)}much happens.")), 1).single().text
        assertEquals(first.trim(), line)
        val endless = seasonRecap(listOf(episode(1, 1, "word ".repeat(80))), 1).single().text
        assertTrue(endless.length <= 220)
        assertTrue(endless.endsWith("word…"))
    }
}
