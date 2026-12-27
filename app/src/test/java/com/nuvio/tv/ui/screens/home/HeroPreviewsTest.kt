package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.util.asStable
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class HeroPreviewsTest {
    private val language = Locale.getDefault()
    private val previews = HeroPreviews(max = 2)

    @After
    fun languageBack() = Locale.setDefault(language)

    private fun item(key: String) = ModernCarouselItem(
        key, key, null, null,
        HeroPreview(key, null, null, null, yearText = null, imdbText = null,
            genres = emptyList<String>().asStable(), poster = null, backdrop = null, imageUrl = null),
        ModernPayload.Catalog(key, key, "movie", "https://example.test", key, null, "movie")
    )

    private fun lookedUp(name: String) = MetaPreview(
        id = name, type = ContentType.MOVIE, name = name, poster = null, posterShape = PosterShape.POSTER, background = null,
        logo = null, description = null, releaseInfo = "2020", imdbRating = 7.5f, genres = emptyList(), runtime = "125 min"
    )

    @Test
    fun `asking again for the same title makes nothing anew`() {
        val item = item("a")
        val details = lookedUp("A")

        val first = previews.of(item, details, emptyMap())

        assertEquals("2h 5m", first.runtimeText)
        assertSame(first, previews.of(item, details, emptyMap()))
    }

    @Test
    fun `newer details show`() {
        val item = item("a")
        previews.of(item, null, emptyMap())

        assertEquals("A", previews.of(item, lookedUp("A"), emptyMap()).title)
        assertEquals("A, longer", previews.of(item, lookedUp("A, longer"), emptyMap()).title)
    }

    @Test
    fun `another language makes them anew`() {
        val item = item("a")
        val details = lookedUp("A")
        val first = previews.of(item, details, emptyMap())

        Locale.setDefault(if (language == Locale.GERMANY) Locale.FRANCE else Locale.GERMANY)

        assertNotSame(first, previews.of(item, details, emptyMap()))
    }

    @Test
    fun `the title asked for longest ago goes first`() {
        val titles = listOf("a", "b", "c").map { item(it) to lookedUp(it) }
        val first = titles.map { (item, details) -> previews.of(item, details, emptyMap()) }

        assertSame(first[2], previews.of(titles[2].first, titles[2].second, emptyMap()))
        assertSame(first[1], previews.of(titles[1].first, titles[1].second, emptyMap()))
        assertNotSame(first[0], previews.of(titles[0].first, titles[0].second, emptyMap()))
    }
}
