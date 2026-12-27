package com.nuvio.tv.core.catalog

import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogExtra
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRowsTest {
    private val asked = mutableListOf<String>()
    private fun genres(vararg names: String, required: Boolean = false) = CatalogExtra("genre", isRequired = required, options = names.toList())

    @Test
    fun `a row for each genre an add-on can be asked for, and one for what is new`() = runTest {
        val made = rows(addon("films", catalog("movie", "top", genres("Action", "War", "Comedy")), catalog("movie", "year", genres("2026", "2025", required = true)),
            catalog("series", "top", genres("Drama")))).addons.first().single()

        assertEquals(listOf("movie/new", "movie/genre.Action", "movie/genre.Comedy", "series/genre.Drama"), made.catalogs.map { "${it.apiType}/${it.id}" })
        assertTrue(made.catalogs.all { it.showInHome })
    }

    @Test
    fun `the genres make way for the moods, and what is new stays`() = runTest {
        val made = rows(addon("films", catalog("movie", "top", genres("Action")), catalog("movie", "year", genres("2026", "2025", required = true))), moods = true)
            .addons.first().single()

        assertEquals(listOf("new"), made.catalogs.map { it.id })
    }

    @Test
    fun `an add-on that cannot be asked for a genre gives no rows`() = runTest {
        assertEquals(emptyList<Addon>(), rows(addon("films", catalog("movie", "top"))).addons.first())
    }

    @Test
    fun `a genre row asks the list for that genre and ends after forty titles`() = runTest {
        val row = row(rows(addon("films", catalog("movie", "top", genres("Action"))), titles = 60), "genre.Action")

        assertEquals(listOf("top:Action"), asked)
        assertEquals(40, row.items.size)
        assertEquals(false, row.hasMore)
        assertEquals("https://films", row.items.first().sourceAddonBaseUrl)
    }

    @Test
    fun `what is new is this year's, with last year's behind it only while there is little`() = runTest {
        val years = catalog("movie", "year", genres("2026", "2025", required = true))
        row(rows(addon("films", years), titles = 30), "new")
        assertEquals(listOf("year:2026"), asked)
        asked.clear()
        row(rows(addon("films", years), titles = 5), "new")
        assertEquals(listOf("year:2026", "year:2025"), asked)
    }

    @Test
    fun `an add-on that does not list the new year yet is asked for the last one`() = runTest {
        row(rows(addon("films", catalog("movie", "year", genres("2025", "2024", required = true)))), "new")
        assertEquals(listOf("year:2025"), asked)
    }

    @Test(expected = java.io.IOException::class)
    fun `a list that cannot be read is an error, not an empty row`() = runTest {
        row(rows(addon("films", catalog("movie", "top", genres("Action"))), fails = true), "genre.Action")
    }

    private suspend fun row(rows: PageRows, id: String): CatalogRow {
        val made = rows.addons.first().single()
        return rows.catalog(made.baseUrl, made.id, made.name, id, id, "movie", 0, emptyMap(), "")
    }

    private fun rows(vararg addons: Addon, titles: Int = 12, fails: Boolean = false, moods: Boolean = false): PageRows {
        val addonRepository = mockk<AddonRepository> { every { getInstalledAddons() } returns flowOf(addons.toList()) }
        val catalogs = mockk<CatalogRepository>()
        every { catalogs.getCatalog(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            asked += "${arg<String>(3)}:${arg<Map<String, String>>(8)["genre"]}"
            if (fails) flowOf(NetworkResult.Loading, NetworkResult.Error("down"))
            else flowOf(NetworkResult.Loading, NetworkResult.Success(catalogRow(arg(0), titles)))
        }
        return PageRows({ addonRepository }, { catalogs }, { "Pages" }, { _, id -> id }, flowOf(moods), { LocalDate.of(2026, 12, 26) })
    }

    private fun catalogRow(baseUrl: String, titles: Int) = CatalogRow(
        addonId = "films", addonName = "films", addonBaseUrl = baseUrl, catalogId = "top", catalogName = "Popular",
        type = ContentType.MOVIE,
        items = (1..titles).map {
            MetaPreview(
                id = "tt$it", type = ContentType.MOVIE, name = "Title $it", poster = null, posterShape = PosterShape.POSTER,
                background = null, logo = null, description = null, releaseInfo = null, imdbRating = null, genres = emptyList()
            )
        },
        hasMore = true
    )

    private fun catalog(type: String, id: String, vararg extra: CatalogExtra) =
        CatalogDescriptor(type = ContentType.fromString(type), rawType = type, id = id, name = id, extra = extra.toList())

    private fun addon(id: String, vararg catalogs: CatalogDescriptor) = Addon(
        id = id, name = id, version = "1", description = null, logo = null, baseUrl = "https://$id",
        catalogs = catalogs.toList(), types = emptyList(), resources = emptyList()
    )
}
