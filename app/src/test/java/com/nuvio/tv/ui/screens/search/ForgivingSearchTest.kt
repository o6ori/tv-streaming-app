package com.nuvio.tv.ui.screens.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForgivingSearchTest {

    @Test
    fun `a dropped letter still finds the title`() {
        assertNotNull(titleDistance("spidrman", "Spider-Man"))
        assertNotNull(titleDistance("spidrman", "Spider-Man: No Way Home"))
        assertNotNull(titleDistance("batmn", "The Batman"))
    }

    @Test
    fun `accents and marks do not matter`() {
        assertEquals(0, titleDistance("amelie", "Amélie"))
        assertEquals(0, titleDistance("spiderman", "Spider-Man"))
        assertEquals(0, titleDistance("wall e", "WALL·E"))
    }

    @Test
    fun `swapped letters count as one slip`() {
        assertEquals(1, titleDistance("the godfahter", "The Godfather"))
        assertEquals(1, titleDistance("lord of the rnigs", "The Lord of the Rings: The Two Towers"))
    }

    @Test
    fun `short words must match exactly and other titles are left out`() {
        assertNull(titleDistance("up", "Us"))
        assertNull(titleDistance("cat", "Cars"))
        assertNull(titleDistance("spidrman", "Superman"))
        assertNull(titleDistance("tom hanks", "Tom and Jerry"))
    }

    @Test
    fun `the nearest title comes first and ties keep the order given`() {
        val titles = listOf("Spider-Man: No Way Home", "Superman", "Along Came a Spider-Man", "Spider-Man", "Spider-Man 2")
        assertEquals(
            listOf("Spider-Man", "Spider-Man: No Way Home", "Spider-Man 2", "Along Came a Spider-Man"),
            nearestTitles("spidrman", titles) { it }
        )
    }

    @Test
    fun `the first letters of the longest words are asked for`() {
        assertEquals(listOf("spid", "spi"), looserQueries("spidrman"))
        assertEquals(listOf("amel", "ame"), looserQueries("Amélie"))
        assertEquals(listOf("godf"), looserQueries("the godfahter"))
        assertEquals(listOf("jura", "park"), looserQueries("jurasic park"))
        assertTrue(looserQueries("up").isEmpty())
    }
}
