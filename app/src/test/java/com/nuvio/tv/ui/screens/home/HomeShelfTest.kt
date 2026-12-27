package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.ui.util.asStable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeShelfTest {
    private fun row(key: String, type: String?) =
        HeroCarouselRow(key = key, title = key, globalRowIndex = 0, items = emptyList<ModernCarouselItem>().asStable(), apiType = type)

    private val home = listOf(row("continue", null), row("popular", "movie"), row("new", "series"), row("anime", "anime"), row("news", "tv"))
        .let { ModernHomePresentationState(rows = it.asStable(), lookups = buildCarouselRowLookups(it)) }

    @Test fun `Movies has the movie rows only`() {
        val movies = home.onShelf(HomeShelf.MOVIES)
        assertEquals(listOf("popular"), movies.rows.list.map { it.key })
        assertEquals(mapOf("popular" to 0), movies.lookups.rowIndexByKey.map)
    }

    @Test fun `Shows has series and anime, not live channels`() {
        assertEquals(listOf("new", "anime"), home.onShelf(HomeShelf.SHOWS).rows.list.map { it.key })
    }

    private fun card(id: String, type: String) = ModernCarouselItem(
        key = id, title = id, subtitle = null, imageUrl = null,
        heroPreview = HeroPreview(
            title = id, logo = null, description = null, contentTypeText = null, yearText = null, imdbText = null,
            genres = emptyList<String>().asStable(), poster = null, backdrop = null, imageUrl = null
        ),
        payload = ModernPayload.Catalog(id, id, type, "", id, null, type)
    )

    private fun full(addon: String, catalog: String, type: String, vararg cards: ModernCarouselItem, title: String = catalog, alone: String? = null) =
        HeroCarouselRow("$addon/$catalog/$type", title, 0, cards.toList().asStable(), catalogId = catalog, addonId = addon, apiType = type, titleOnItsPage = alone)

    private fun page(vararg rows: HeroCarouselRow) = ModernHomePresentationState(rows.toList().asStable(), buildCarouselRowLookups(rows.toList()))
    private fun films(from: Int, to: Int) = (from..to).map { card("tt$it", "movie") }.toTypedArray()
    private fun shows(from: Int, to: Int) = (from..to).map { card("ts$it", "series") }.toTypedArray()

    private val filled = page(
        full("builtin.scout", "picked", "scout", *films(20, 24), *shows(20, 21)),
        full("builtin.scout", "trending_for_you", "scout", *films(20, 24)),
        full("builtin.scout", "gems", "scout", *films(30, 34)),
        full("builtin.moods", "mood_feel_good", "scout", *films(50, 54), *shows(50, 54)),
        full("builtin.moods", "mood_feel_good", "movie", *films(50, 54)),
        full("builtin.moods", "mood_feel_good", "series", *shows(50, 54)),
        full("builtin.topten", "topten", "movie", *films(1, 10)),
        full("builtin.topten", "topten", "series", *shows(1, 10)),
        full("builtin.pages", "genre.Action", "movie", *films(1, 5)),
        full("builtin.pages", "new", "movie", *films(40, 45)),
        full("builtin.pages", "genre.Drama", "series", *shows(1, 5)),
        full("com.linvo.cinemeta", "top", "movie", *films(1, 15), title = "Popular · Movies", alone = "Popular"),
        full("own.addon", "list", "movie", *films(1, 3))
    )

    @Test fun `Movies begins with its Top 10 and the picks, then the moods, and ends with genres if there are any`() {
        assertEquals(
            listOf("topten", "picked", "trending_for_you", "new", "mood_feel_good", "gems", "top", "list", "genre.Action"),
            filled.onShelf(HomeShelf.MOVIES).rows.list.map { it.catalogId }
        )
    }

    @Test fun `picks on Movies are films, and a handful of shows is no row on Shows`() {
        val picked = filled.onShelf(HomeShelf.MOVIES).rows.list.first { it.catalogId == "picked" }
        assertEquals(listOf("tt20", "tt21", "tt22", "tt23", "tt24"), picked.items.list.map { it.key })
        assertEquals(listOf("topten", "mood_feel_good", "genre.Drama"), filled.onShelf(HomeShelf.SHOWS).rows.list.map { it.catalogId })
    }

    @Test fun `the popular list goes on where the Top 10 ends, and does not say Movies on Movies`() {
        val popular = filled.onShelf(HomeShelf.MOVIES).rows.list.first { it.catalogId == "top" }
        assertEquals((11..15).map { "tt$it" }, popular.items.list.map { it.key })
        assertEquals("Popular", popular.title)
    }

    @Test fun `Home has no Top 10, no genre rows and not the starter add-on's lists, but keeps what the viewer added`() {
        assertEquals(
            listOf("picked", "trending_for_you", "gems", "mood_feel_good", "new", "list"),
            filled.onShelf(HomeShelf.HOME).rows.list.map { it.catalogId }
        )
    }

    @Test fun `a mood on Home mixes films and shows, and has one kind on the other pages`() {
        fun types(shelf: HomeShelf) = filled.onShelf(shelf).rows.list.single { it.addonId == "builtin.moods" }.items.list
            .map { (it.payload as ModernPayload.Catalog).itemType }.toSet()
        assertEquals(setOf("movie", "series"), types(HomeShelf.HOME))
        assertEquals(setOf("movie"), types(HomeShelf.MOVIES))
        assertEquals(setOf("series"), types(HomeShelf.SHOWS))
    }

    @Test fun `a page gives back the same rows while nothing in them changed`() {
        val movies = ShelfRows(HomeShelf.MOVIES)
        val before = movies.of(filled).rows.list
        val after = movies.of(page(*filled.rows.list.toTypedArray())).rows.list
        before.zip(after).forEach { (old, new) -> assertSame(old, new) }
    }

    @Test fun `what is being watched stands on Home only`() {
        fun next(id: String, type: String) = card(id, type).copy(payload = ModernPayload.ContinueWatching(ContinueWatchingItem.InProgress(
            com.nuvio.tv.domain.model.WatchProgress(
                contentId = id, contentType = type, name = id, poster = null, backdrop = null, logo = null, videoId = id,
                season = null, episode = null, episodeTitle = null, position = 1, duration = 10, lastWatched = 1
            ))))
        val home = page(HeroCarouselRow(MODERN_CONTINUE_WATCHING_ROW_KEY, "Continue", -1, listOf(next("a", "movie"), next("b", "series")).asStable()))
        assertEquals(emptyList<String>(), home.onShelf(HomeShelf.MOVIES).rows.list.map { it.key })
        assertEquals(emptyList<String>(), home.onShelf(HomeShelf.SHOWS).rows.list.map { it.key })
        assertEquals(listOf("a", "b"), home.onShelf(HomeShelf.HOME).rows.list.single().items.list.map { it.key })
    }

    @Test fun `Home keeps everything`() {
        assertSame(home, home.onShelf(HomeShelf.HOME))
    }

    @Test fun `all three pages run behind the menu`() {
        assertTrue(listOf("home", "movies", "shows").all(HomeShelf::isShelfRoute))
        assertFalse(HomeShelf.isShelfRoute("search"))
        assertFalse(HomeShelf.isShelfRoute(null))
    }
}
