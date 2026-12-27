package com.nuvio.tv.core.catalog

import com.nuvio.tv.core.image.ServiceCardArt
import com.nuvio.tv.domain.model.TmdbCollectionMediaType
import com.nuvio.tv.domain.model.TmdbCollectionSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceCardsTest {
    private val key = MutableStateFlow("")
    private var offered: Set<Int>? = setOf(8, 119, 337)
    private val cards = ServiceCards(
        keys = key,
        region = { "GB" },
        words = { ServiceCards.Words("Streaming services", "Movies", "Shows") },
        offered = { _, _ -> offered }
    )

    @Test
    fun `without a key there is no row, and the row comes when a key is typed`() = runBlocking {
        assertEquals(emptyList<Any>(), cards.collections.first())
        key.value = "k"
        val row = withTimeout(5_000) { cards.collections.drop(1).first() }.single()
        assertEquals("Streaming services", row.title)
        assertEquals(ServiceCards.HOME_KEY, "collection_${row.id}")
    }

    @Test
    fun `only services of the viewer's country show, and each opens its popular shows and movies there`() = runBlocking {
        key.value = "k"
        val row = withTimeout(5_000) { cards.collections.take(2).toList() }.last().single()
        assertEquals(listOf("Netflix", "Prime Video", "Disney+"), row.folders.map { it.title })
        val sources = row.folders[1].sources.map { it as TmdbCollectionSource }
        assertEquals(listOf(TmdbCollectionMediaType.TV, TmdbCollectionMediaType.MOVIE), sources.map { it.mediaType })
        assertTrue(sources.all { it.filters.watchRegion == "GB" && it.filters.withWatchProviders == "119" })
    }

    @Test
    fun `the row stands below the Top 10 rows, also when Home was put in order before there was a key`() {
        val top = listOf("movie", "series").map { BuiltInCatalogs.homeKey(TopTenRows.ADDON_ID, it, "topten") }
        val saved = top + "other_movie_top"
        assertEquals(top + ServiceCards.HOME_KEY + "other_movie_top", BuiltInCatalogs(setOf(cards)).withDefaultFirst(saved))
    }

    @Test
    fun `a card's page finds the card without waiting for TMDB`() {
        assertEquals("Hulu", cards.collectionForFolders(ServiceCards.COLLECTION_ID)?.folders?.single { it.id == "hulu" }?.title)
        assertEquals(null, cards.collectionForFolders("other"))
    }

    @Test
    fun `each service gets a scene of its own, and is plain without one`() {
        val scenes = ServiceScenes.pick(listOf(
            StreamingService.NETFLIX to listOf("/a.jpg", "/b.jpg"), StreamingService.HULU to listOf("/a.jpg", "/c.jpg"), StreamingService.PEACOCK to listOf("/a.jpg")
        ))
        assertEquals(listOf("a", "c"), scenes.values.map { it.substringAfterLast('/').substringBefore('.') })
        assertEquals(null, scenes[StreamingService.PEACOCK])
        val card = ServiceCardArt.card("Prime Video", 5, "https://image.tmdb.org/t/p/w1280/a.jpg")
        assertEquals("https://image.tmdb.org/t/p/w1280/a.jpg", ServiceCardArt.sceneOf(card))
        assertEquals(null, ServiceCardArt.sceneOf(ServiceCardArt.card("Prime Video", 5)))
        assertEquals("https://image.tmdb.org/t/p/w1280/a.jpg", ServiceCardArt.sceneOf(ServiceCardArt.wide(5, "https://image.tmdb.org/t/p/w1280/a.jpg")))
    }

    @Test
    fun `the row is there before its pictures are`() = runBlocking {
        val row = ServiceCards(
            keys = MutableStateFlow("k"), region = { "GB" }, words = { ServiceCards.Words("Streaming services", "Movies", "Shows") }, offered = { _, _ -> setOf(8) },
            scenes = { _, _, _ -> kotlinx.coroutines.flow.flowOf(emptyMap(), mapOf(StreamingService.NETFLIX to "https://p/a.jpg")) }
        )
        val pictures = withTimeout(5_000) { row.collections.take(3).toList() }.drop(1).map { ServiceCardArt.sceneOf(it.single().folders.single().coverImageUrl!!) }
        assertEquals(listOf(null, "https://p/a.jpg"), pictures)
    }

    @Test
    fun `when TMDB could not say what a country has, all services show`() {
        assertEquals(StreamingService.entries.toList(), servicesIn(null).map { it.first })
        assertEquals(emptyList<Any>(), servicesIn(setOf(1)))
    }
}
