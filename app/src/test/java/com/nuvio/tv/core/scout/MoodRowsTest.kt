package com.nuvio.tv.core.scout

import com.nuvio.tv.core.catalog.BuiltInCatalogs
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.ScoutPick
import com.nuvio.tv.domain.model.ScoutSettings
import com.nuvio.tv.domain.model.TmdbCollectionMediaType
import com.nuvio.tv.domain.model.catalogRowLegacyKey
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodRowsTest {
    private val asked = mutableListOf<Pair<String, TmdbCollectionMediaType?>>()

    private var listed = emptyList<MetaPreview>()
    private var minutes = emptyMap<Int, Int?>()

    private fun title(id: Int, type: String) = MetaPreview(
        id = "tmdb:$id", type = ContentType.fromString(type), rawType = type, name = "T$id", poster = null, posterShape = PosterShape.POSTER,
        background = null, logo = null, description = null, releaseInfo = null, imdbRating = null, genres = emptyList()
    )

    private fun rows(vararg picks: String = arrayOf(ScoutCatalogProvider.CATALOG_PICKED), settings: ScoutSettings = ScoutSettings()): MoodRows {
        val scout = mockk<ScoutCatalogProvider> {
            every { addons } returns flowOf(if (picks.isEmpty()) emptyList() else listOf(Addon(
                id = ScoutCatalogProvider.ADDON_ID, name = "For you", version = "1", description = null, logo = null, baseUrl = ScoutCatalogProvider.BASE_URL,
                catalogs = picks.map { CatalogDescriptor(type = ContentType.UNKNOWN, rawType = "scout", id = it, name = it) }, types = emptyList(), resources = emptyList()
            )))
            every { leaveOutNow } returns flowOf(ScoutLeaveOut.of(settings))
            coEvery { sliceItems(any(), any(), any(), any()) } answers {
                asked += firstArg<ScoutSlice>().id to secondArg()
                listed
            }
        }
        return MoodRows(scout, { pick -> minutes[pick.tmdbId]?.let { ScoutPickDetail(minutes = it) } }, { "Moods" }, { it.id })
    }

    private suspend fun MoodRows.ids(type: String) = addons.first().flatMap { it.catalogs }.filter { it.apiType == type }.map { it.id }

    @Test
    fun `each page has moods of its own kind and Home mixes them`() = runTest {
        val made = rows()
        listOf("scout", "movie", "series").forEach { assertTrue(it, "mood_feel_good" in made.ids(it)) }
        assertTrue("length_90" in made.ids("movie"))
        assertFalse("length_90" in made.ids("series"))
        assertTrue("theme_miniseries" in made.ids("series"))
        assertFalse("theme_miniseries" in made.ids("movie"))
    }

    @Test
    fun `every row has titles of its kind to ask for`() = runTest {
        val made = rows()
        made.ids("movie").forEach { assertTrue(it, ScoutSlices.byId(it)?.movie != null) }
        made.ids("series").forEach { assertTrue(it, ScoutSlices.byId(it)?.tv != null) }
        made.ids("scout").forEach { id -> assertTrue(id, ScoutSlices.byId(id)?.let { it.movie != null && it.tv != null } == true) }
    }

    @Test
    fun `no picks, no moods`() = runTest {
        assertEquals(emptyList<Addon>(), rows(picks = emptyArray()).addons.first())
        assertEquals(emptyList<Addon>(), rows(ScoutCatalogProvider.CATALOG_GEMS).addons.first())
    }

    @Test
    fun `a row asks for films, for shows or for both`() = runTest {
        val made = rows()
        listOf("movie", "series", "scout").forEach { made.catalog(MoodRows.BASE_URL, MoodRows.ADDON_ID, "", "mood_mind", "", it, 0, emptyMap(), "") }
        assertEquals(listOf("mood_mind" to TmdbCollectionMediaType.MOVIE, "mood_mind" to TmdbCollectionMediaType.TV, "mood_mind" to null), asked)
    }

    private suspend fun MoodRows.titles(id: String, type: String) = catalog(MoodRows.BASE_URL, MoodRows.ADDON_ID, "", id, "", type, 0, emptyMap(), "").items.map { it.id }

    @Test
    fun `short films and episodes are short, and one of unknown length is left out`() = runTest {
        listed = (1..4).map { title(it, "movie") }
        minutes = mapOf(1 to 88, 2 to 102, 3 to null, 4 to 90)
        assertEquals(listOf("tmdb:1", "tmdb:4"), rows().titles("length_90", "movie"))

        listed = (1..3).map { title(it, "series") }
        minutes = mapOf(1 to 47, 2 to 22, 3 to 30)
        assertEquals(listOf("tmdb:2", "tmdb:3"), rows().titles("length_quick_episode", "series"))
    }

    @Test
    fun `other rows ask for no lengths`() = runTest {
        listed = listOf(title(1, "movie"))
        assertEquals(listOf("tmdb:1"), rows().titles("mood_mind", "movie"))
    }

    @Test(expected = java.io.IOException::class)
    fun `when no length can be read the row is tried again later`() = runTest {
        listed = listOf(title(1, "movie"), title(2, "movie"))
        rows().titles("length_90", "movie")
    }

    @Test
    fun `new means first out within a year and a half`() {
        val now = java.time.Instant.parse("2026-12-26T12:00:00Z").toEpochMilli()
        fun new(released: String?) = scoutIsNew(ScoutPick(1, false, "T", released = released), now)
        assertTrue(new("2026-11-01"))
        assertTrue(new("2025-07-10"))
        assertFalse(new("2021-12-15"))
        assertFalse(new(null))
    }

    @Test
    fun `in an order the viewer saved the moods stand below the picks, in their own order`() {
        val made = rows()
        val picked = catalogRowLegacyKey(ScoutCatalogProvider.ADDON_ID, "scout", ScoutCatalogProvider.CATALOG_PICKED)
        val order = BuiltInCatalogs(setOf(made)).withDefaultFirst(listOf("a", picked, "b"))
        assertEquals(listOf("a", picked) + made.defaultFirstKeys + "b", order)
    }
}
