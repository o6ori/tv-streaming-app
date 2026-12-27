package com.nuvio.tv.ui.screens.search

import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchPostersTest {
    private fun title(id: String, name: String = id, type: String = "movie", year: String? = null, score: Float? = null, shape: PosterShape = PosterShape.POSTER) =
        MetaPreview(id = id, type = ContentType.fromString(type), rawType = type, name = name, poster = null, posterShape = shape, background = null,
            logo = null, description = null, releaseInfo = year, imdbRating = score, genres = emptyList())

    private fun row(base: String, vararg titles: MetaPreview) = CatalogRow(
        addonId = base, addonName = base, addonBaseUrl = base, catalogId = "c", catalogName = "c", type = ContentType.MOVIE, items = titles.toList())

    @Test
    fun `lists are mixed, and a title stands there once with the add-on that had it first`() {
        val mixed = mixedPosters(listOf(row("a", title("1"), title("2")), row("b", title("3"), title("1"), title("4"))))
        assertEquals(listOf("1" to "a", "3" to "b", "2" to "a", "4" to "b"), mixed.map { it.item.id to it.addonBaseUrl })
    }

    @Test
    fun `the same film under two ids is one poster, and takes the score the other list knows`() {
        val mixed = mixedPosters(listOf(row("a", title("tmdb:5", "Dune", year = "2021")), row("b", title("tt5", "Dune", year = "2021", score = 8.0f), title("tt6", "Dune", year = "1984"))))
        assertEquals(listOf("tmdb:5", "tt6"), mixed.map { it.item.id })
        assertEquals(8.0f, mixed.first().item.imdbRating)
    }

    @Test
    fun `a film and a show of one name are two`() {
        assertEquals(2, mixedPosters(listOf(row("a", title("1", "Fargo", year = "1996"), title("2", "Fargo", "series", "2014"), title("1", "Fargo", "series", "2014")))).size)
    }

    @Test
    fun `cards that only stand in are left out, and every poster is upright`() {
        val mixed = mixedPosters(listOf(row("a", title("__placeholder_1"), title("w", shape = PosterShape.LANDSCAPE))))
        assertEquals(listOf("w" to PosterShape.POSTER), mixed.map { it.item.id to it.item.posterShape })
    }

    @Test
    fun `the best match comes first, then the add-ons' own order`() {
        val found = foundPosters(listOf(row("a", title("1", "The Wolf"), title("2", "Other"), title("3", "Wolf Hall")), row("b", title("4", "Wolf", "series"))), " wolf ")
        assertEquals(listOf("4", "3", "1", "2"), found.map { it.item.id })
    }

    @Test
    fun `titles on the screen stay where they are and new ones follow`() {
        val a = mixedPosters(listOf(row("a", title("1"), title("2"), title("3"))))
        val b = mixedPosters(listOf(row("a", title("9"), title("3"), title("1"))))
        assertEquals(listOf("1", "3", "9"), inShownOrder(a, b).map { it.item.id })
    }

    @Test
    fun `keys type, delete and never start with a space`() {
        val d = SEARCH_LETTERS.indexOf('D')
        assertEquals("D", typedAfter("", d))
        assertEquals("Ad", typedAfter("A", d))
        assertEquals("", typedAfter("", SEARCH_KEY_SPACE))
        assertEquals("A ", typedAfter("A ", SEARCH_KEY_SPACE))
        assertEquals("A", typedAfter("Ad", SEARCH_KEY_DELETE))
        assertEquals("", typedAfter("", SEARCH_KEY_DELETE))
        assertEquals(listOf(5, 11, 17, 23, 29, 35, 37), (0..37).filter(::isLastKeyColumn))
    }
}
