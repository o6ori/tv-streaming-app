package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.ui.util.asStable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameDeckTest {
    private fun item(id: String, title: String = id) = ModernCarouselItem(
        id, title, null, null,
        HeroPreview(title, null, null, null, yearText = null, imdbText = null,
            genres = emptyList<String>().asStable(), poster = null, backdrop = null, imageUrl = null),
        ModernPayload.Catalog(id, id, "movie", "https://example.test", id, null, "movie")
    )
    private val deck = FrameDeck()
    private val owners get() = deck.pages.map { it.item.key }

    @Test
    fun `choosing a title that is ready builds nothing`() {
        listOf("a", "b", "c").forEach { deck.complete(item(it)) }
        val before = deck.pages

        deck.choose(item("b"))

        assertSame(before, deck.pages)
    }

    @Test
    fun `a title nobody foresaw comes with its name first and its details later`() {
        deck.complete(item("a"))

        deck.choose(item("z"))
        assertFalse(deck.pages.last().whole)

        deck.complete(item("z"))
        assertTrue(deck.pages.last().whole)
        assertEquals(listOf("a", "z"), owners)
    }

    @Test
    fun `the first title of a page is whole at once`() {
        deck.choose(item("a"))

        assertTrue(deck.pages.single().whole)
    }

    @Test
    fun `a title made ready ahead comes in two steps`() {
        deck.choose(item("a"))

        deck.foresee(item("b"))
        assertFalse(deck.has(item("b")))
        deck.complete(item("b"))
        assertTrue(deck.has(item("b")))

        deck.foresee(item("b"))
        assertTrue("one that is whole stays so", deck.has(item("b")))
    }

    @Test
    fun `news about a title changes its page in place`() {
        listOf("a", "b").forEach { deck.complete(item(it)) }

        deck.choose(item("a", "A better name"))

        assertEquals(listOf("A better name", "b"), deck.pages.map { it.item.title })
        assertTrue(deck.pages.first().whole)
    }

    @Test
    fun `titles that are far away again go`() {
        listOf("a", "b", "c").forEach { deck.complete(item(it)) }

        deck.keepOnly(listOf(item("b"), item("c")))

        assertEquals(listOf("b", "c"), owners)
    }

    @Test
    fun `the name is written out only for a title without a logo or with a late one`() {
        assertFalse(nameInLetters(logo = "l", drawn = null, complete = true, overdue = false))
        assertTrue(nameInLetters(logo = "l", drawn = null, complete = true, overdue = true))
        assertFalse(nameInLetters(logo = "l", drawn = "l", complete = true, overdue = true))
        assertFalse(nameInLetters(logo = null, drawn = null, complete = false, overdue = false))
        assertTrue(nameInLetters(logo = null, drawn = null, complete = true, overdue = false))
        assertTrue(nameInLetters(logo = null, drawn = null, complete = false, overdue = true))
    }

    @Test
    fun `it knows which way the viewer goes along a row`() {
        val way = RowWay()

        assertEquals(-1, way.previous("one", 0))
        assertEquals(0, way.previous("one", 1))
        assertEquals("the same title again changes nothing", 0, way.previous("one", 1))
        assertEquals(1, way.previous("one", 0))
        assertEquals(-1, way.previous("two", 3))
    }
}
