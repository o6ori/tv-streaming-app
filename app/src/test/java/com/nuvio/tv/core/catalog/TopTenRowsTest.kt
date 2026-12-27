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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TopTenRowsTest {
    private val asked = mutableListOf<String>()

    @Test
    fun `popular films and shows of the first add-on that has them each get a row`() = runTest {
        val rows = rows(
            addon("subtitles"),
            addon("films", catalog("movie", "new"), catalog("movie", "top"), catalog("series", "top")),
            addon("other", catalog("movie", "popular"))
        )

        val made = rows.addons.first().single()

        assertEquals(listOf("movie", "series"), made.catalogs.map { it.apiType })
        assertEquals(listOf("Top 10 movies", "Top 10 shows"), made.catalogs.map { it.name })
        assertTrue(TopTenRows.isTopTen(made.id))
    }

    @Test
    fun `a popular list that needs a choice first is not used`() = runTest {
        val rows = rows(addon("films", catalog("movie", "top", CatalogExtra("genre", isRequired = true))))

        assertEquals(emptyList<Addon>(), rows.addons.first())
    }

    @Test
    fun `when the first add-on is down the next one with a popular list fills the row`() = runTest {
        val rows = rows(addon("films", catalog("movie", "top")), addon("other", catalog("movie", "popular")), down = setOf("films"))

        assertEquals(10, row(rows, "movie").items.size)
        assertEquals(listOf("films:movie:top", "other:movie:popular"), asked)
    }

    @Test
    fun `an add-on switched off gives no row`() = runTest {
        val rows = rows(addon("films", catalog("movie", "top")).copy(enabled = false))

        assertEquals(emptyList<Addon>(), rows.addons.first())
    }

    @Test
    fun `the row holds the first ten in the add-on's order and no more pages`() = runTest {
        val rows = rows(addon("films", catalog("movie", "top")), titles = 30)

        val row = row(rows, "movie")

        assertEquals((1..10).map { "Title $it" }, row.items.map { it.name })
        assertEquals(false, row.hasMore)
        assertEquals(listOf("films:movie:top"), asked)
        assertEquals("https://films", row.items.first().sourceAddonBaseUrl)
    }

    @Test(expected = java.io.IOException::class)
    fun `a list that cannot be read is an error, not an empty row`() = runTest {
        row(rows(addon("films", catalog("movie", "top")), titles = 0, fails = true), "movie")
    }

    private suspend fun row(rows: TopTenRows, type: String): CatalogRow {
        val made = rows.addons.first().single()
        val catalog = made.catalogs.first { it.apiType == type }
        return rows.catalog(made.baseUrl, made.id, made.name, catalog.id, catalog.name, type, 0, emptyMap(), "")
    }

    private fun rows(vararg addons: Addon, titles: Int = 12, fails: Boolean = false, down: Set<String> = emptySet()): TopTenRows {
        val addonRepository = mockk<AddonRepository> { every { getInstalledAddons() } returns flowOf(addons.toList()) }
        val catalogs = mockk<CatalogRepository>()
        every { catalogs.getCatalog(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            asked += "${arg<String>(1)}:${arg<String>(5)}:${arg<String>(3)}"
            if (fails || arg<String>(1) in down) flowOf(NetworkResult.Loading, NetworkResult.Error("down"))
            else flowOf(NetworkResult.Loading, NetworkResult.Success(catalogRow(arg(0), titles)))
        }
        return TopTenRows({ addonRepository }, { catalogs }, "Top 10", { if (it == "movie") "Top 10 movies" else "Top 10 shows" })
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
