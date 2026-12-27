package com.nuvio.tv.domain.model

import androidx.compose.ui.focus.FocusDirection
import com.nuvio.tv.data.local.HiddenTitlesStore
import com.nuvio.tv.data.local.HiddenTitlesStore.Companion.hiding
import com.nuvio.tv.ui.screens.home.ContinueWatchingItem
import com.nuvio.tv.ui.components.posteroptions.moveToNeighbour
import com.nuvio.tv.ui.screens.home.HomeRow
import com.nuvio.tv.ui.screens.home.HomeUiState
import com.nuvio.tv.ui.screens.home.withoutHidden
import com.nuvio.tv.ui.screens.home.withoutHiddenProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class HiddenTitlesTest {
    private fun item(id: String, name: String = id, type: String = "movie", imdb: String? = null) = MetaPreview(
        id = id, type = ContentType.fromString(type), rawType = type, name = name, poster = null,
        posterShape = PosterShape.POSTER, background = null, logo = null, description = null,
        releaseInfo = null, imdbRating = null, genres = emptyList(), imdbId = imdb
    )

    private fun row(vararg items: MetaPreview) = CatalogRow(
        addonId = "a", addonName = "A", addonBaseUrl = "https://a", catalogId = "c", catalogName = "C",
        type = ContentType.MOVIE, items = items.toList()
    )

    private val hidden = HiddenTitles(listOf(HiddenTitle("tt1", series = false, name = "Amélie", ids = setOf("tt1", "tmdb:194"))))

    @Test
    fun `a hidden title is gone under every id it is known by`() {
        val shown = row(item("tt1"), item("tt2"), item("tmdb:194"), item("x", imdb = "tt1")).withoutHidden(hidden)
        assertEquals(listOf("tt2"), shown.items.map { it.id })
    }

    @Test
    fun `a show with the same number as a hidden film stays`() {
        assertFalse(hidden.hides(item("tmdb:194", type = "series")))
        assertTrue(hidden.hides(item("tmdb:194", type = "movie")))
    }

    @Test
    fun `rows without hidden titles are handed back untouched`() {
        val row = row(item("tt2"))
        assertSame(row, row.withoutHidden(hidden))
        assertSame(row, row.withoutHidden(null))
    }

    @Test
    fun `search finds it by its whole name only`() {
        val found = row(item("tt1", "Amélie"), item("tt2", "Amelia"))
        assertEquals(listOf("tt1", "tt2"), found.withoutHiddenUnlessNamed(hidden, " amelie ").items.map { it.id })
        assertEquals(listOf("tt2"), found.withoutHiddenUnlessNamed(hidden, "ameli").items.map { it.id })
    }

    @Test
    fun `it leaves Continue watching too`() {
        fun watching(id: String) = ContinueWatchingItem.InProgress(
            WatchProgress(contentId = id, contentType = "movie", name = id, poster = null, backdrop = null, logo = null,
                videoId = id, season = null, episode = null, episodeTitle = null, position = 1, duration = 10, lastWatched = 1)
        )
        val state = HomeUiState(continueWatchingItems = listOf(watching("tt1"), watching("tt2")))
        assertEquals(1, state.withoutHiddenProgress(hidden).continueWatchingItems.size)
        assertSame(state, state.withoutHiddenProgress(HiddenTitles()))
    }

    @Test
    fun `the list survives being saved and hiding twice keeps one entry`() {
        val twice = hidden.hiding(HiddenTitle("tmdb:194", series = false, name = "Amelie", ids = setOf("tmdb:194")))
        assertEquals(1, twice.titles.size)
        assertEquals(setOf("tt1", "tmdb:194"), twice.titles.single().ids)
        assertEquals(twice, HiddenTitlesStore.decode(HiddenTitlesStore.encode(twice)))
        assertTrue(HiddenTitlesStore.decode("broken").isEmpty)
    }

    @Test
    fun `rows and the top of Home lose it at once`() {
        val home = HomeUiState(
            homeRows = listOf(HomeRow.Catalog(row(item("tt1"), item("tt2")))),
            catalogRows = listOf(row(item("tt1"), item("tt2"))),
            heroItems = listOf(item("tt1"), item("tt3"))
        ).withoutHidden(hidden)
        assertEquals(listOf("tt2"), (home.homeRows.single() as HomeRow.Catalog).row.items.map { it.id })
        assertEquals(listOf("tt2"), home.catalogRows.single().items.map { it.id })
        assertEquals(listOf("tt3"), home.heroItems.map { it.id })
    }

    @Test
    fun `focus goes to the poster beside it, and to another row only when it was alone`() {
        fun tried(works: FocusDirection?): List<FocusDirection> = buildList { moveToNeighbour { add(it); it == works } }
        assertEquals(listOf(FocusDirection.Right), tried(FocusDirection.Right))
        assertEquals(listOf(FocusDirection.Right, FocusDirection.Left), tried(FocusDirection.Left))
        assertEquals(FocusDirection.Down, tried(FocusDirection.Down).last())
        assertFalse(moveToNeighbour { false })
    }
}
