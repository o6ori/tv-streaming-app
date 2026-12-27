package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.ui.util.StableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SharedRowTitlesTest {
    private fun row(title: String, type: String?) =
        HeroCarouselRow(key = "$title-$type", title = title, globalRowIndex = 0, items = StableList(), apiType = type)

    private fun titles(vararg rows: HeroCarouselRow) = withTypesOnSharedTitles(rows.toList(), "Movies", "Shows").map { it.title }

    @Test
    fun `film and series rows of one name say which they are`() {
        assertEquals(
            listOf("Popular · Movies", "Popular · Shows", "New"),
            titles(row("Popular", "movie"), row("popular ".trim().replaceFirstChar { it.uppercase() }, "series"), row("New", "movie"))
        )
    }

    @Test
    fun `rows of one kind and rows without a type keep their name`() {
        assertEquals(listOf("Popular", "Popular"), titles(row("Popular", "movie"), row("Popular", "movie")))
        assertEquals(listOf("Mine", "Mine"), titles(row("Mine", null), row("Mine", "movie")))
    }

    @Test
    fun `nothing is copied when every name is its own`() {
        val rows = listOf(row("Popular", "movie"), row("New", "series"))
        assertSame(rows, withTypesOnSharedTitles(rows, "Movies", "Shows"))
    }
}
