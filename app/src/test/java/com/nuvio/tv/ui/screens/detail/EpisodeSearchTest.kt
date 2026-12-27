package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.domain.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeSearchTest {
    private fun episode(season: Int, number: Int, title: String, about: String? = null) =
        Video(id = "s${season}e$number", title = title, released = null, thumbnail = null, season = season, episode = number, overview = about)

    private val show = listOf(
        episode(0, 5, "Behind the scenes"),
        episode(1, 1, "Pilot", "A teacher learns he is ill."),
        episode(1, 5, "Gray Matter", "An old friend offers him money."),
        episode(2, 5, "Breakage", "A turtle crosses the desert."),
        episode(2, 6, "Peekaboo"),
        episode(3, 10, "La Mosca é aquí", "A fly gets into the lab."),
        episode(4, 1, "Box Cutter", "Money troubles.")
    )

    private fun ids(query: String) = findEpisodes(show, query).map { it.id }

    @Test
    fun `it finds an episode by its number in every way people write it`() {
        listOf("s2e5", "S02E05", "2x05", "205", "s2 e5", "season 2 episode 5", "2 5").forEach { assertEquals(it, "s2e5", ids(it).first()) }
        assertEquals(listOf("s1e5", "s2e5", "s0e5"), ids("5"))
        assertEquals("s3e10", ids("310").first())
        assertTrue(ids("s9e9").isEmpty())
    }

    @Test
    fun `an episode counted on past two hundred is found by that number too`() {
        assertEquals(listOf("s2e5", "s1e205"), findEpisodes(show + episode(1, 205, "Long run"), "205").map { it.id })
    }

    @Test
    fun `it finds by name, also with a letter wrong and without accents, names before descriptions`() {
        assertEquals(listOf("s2e5"), ids("breakage"))
        assertEquals(listOf("s2e5"), ids("breakege"))
        assertEquals(listOf("s1e5"), ids("matter"))
        assertEquals(listOf("s3e10"), ids("mosca e aqui"))
        assertEquals(listOf("s4e1"), ids("box"))
    }

    @Test
    fun `it finds by words of the description`() {
        assertEquals(listOf("s2e5"), ids("turtle desert"))
        assertEquals(listOf("s1e5", "s4e1"), ids("money"))
        assertTrue(ids("a").none { it == "s4e1" })
        assertTrue(ids("").isEmpty())
        assertTrue(ids("  ").isEmpty())
        assertTrue(ids("?!").isEmpty())
    }
}
