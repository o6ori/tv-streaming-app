package com.nuvio.tv.core.tracking

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.OwnRating
import com.nuvio.tv.data.local.OwnRatings
import com.nuvio.tv.data.local.OwnRatingsStore
import com.nuvio.tv.data.local.TraktSettingsDataStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class OwnRatingsTest {
    private class Memory : OwnRatingsStore {
        // Through the text it is kept as, so what is kept is tested too.
        private var text = ""
        override val all = MutableStateFlow<Map<String, OwnRating>?>(emptyMap())
        override suspend fun change(profileId: Int, edit: (Map<String, OwnRating>) -> Map<String, OwnRating>): Map<String, OwnRating> {
            text = OwnRatings.encode(edit(OwnRatings.decode(text)))
            return OwnRatings.decode(text).also { all.value = it }
        }
    }

    private class Service(override val providerId: TrackingProviderId) : TrackingRatingProvider, TrackingProvider {
        val got = mutableListOf<Int?>()
        var fail: Exception? = null
        var hang = false
        var there: Double? = null
        override val changes = MutableStateFlow(0)
        override val isAuthenticated = MutableStateFlow(true)
        override val descriptor = TrackingProviderDescriptor(providerId, providerId.storageId, setOf(TrackingCapability.RATINGS))
        override fun supports(media: TrackingMediaReference) = true
        override fun rating(media: TrackingMediaReference) = there
        override suspend fun rate(profileId: Int, media: TrackingMediaReference, rating: Int?): TrackingMutationResult {
            if (hang) awaitCancellation()
            fail?.let { throw it }
            got += rating
            return TrackingMutationResult(1)
        }
    }

    private val on = MutableStateFlow(true)
    private val profile = MutableStateFlow(1)
    private val store = Memory()
    private val trakt = Service(TrackingProviderId.TRAKT)
    private val simkl = Service(TrackingProviderId.SIMKL)
    private val film = TrackingMediaReference(
        TrackingMediaKind.MOVIE, "Dune", 2021, TrackingExternalIds(imdb = "tt1160419", tmdb = 438631),
        catalog = TrackingCatalogReference("tt1160419", "movie")
    )

    private fun TestScope.ratings(vararg services: Service) = TrackingRatings(
        services.toList(), TrackingProviderRegistry(services.toList<TrackingProvider>()),
        mockk<TraktSettingsDataStore> { every { ratingsOn } returns on },
        mockk<ProfileManager> { every { activeProfileId } returns profile },
        store, backgroundScope, { 1_000_000 + currentTime }
    )

    @Test
    fun `a rating needs no account and is kept`() = runTest {
        val ratings = ratings()
        assertEquals(TrackingRatingState(isAvailable = true), ratings.current(film))
        assertEquals(emptyList<TrackingProviderId>(), ratings.rate(film, 8))
        assertEquals(8.0, ratings.observe(film).first().rating)
        // An episode has its own.
        val episode = film.copy(kind = TrackingMediaKind.SHOW, episode = TrackingEpisode(1, 2, "Two", tvdbId = 5))
        ratings.rate(episode, 3)
        assertEquals(8.0, ratings.current(film).rating)
        assertEquals(3.0, ratings.current(episode).rating)
        assertEquals(listOf(film, episode), store.all.value!!.values.map { it.media })
        ratings.rate(film, null)
        assertNull(ratings.current(film).rating)
        on.value = false
        assertFalse(ratings.current(episode).isAvailable)
    }

    @Test
    fun `one service failing leaves the others done and gets it later`() = runTest {
        val ratings = ratings(trakt, simkl)
        simkl.fail = IOException("down")
        assertEquals(listOf(TrackingProviderId.SIMKL), ratings.rate(film, 8))
        assertEquals(listOf<Int?>(8), trakt.got)
        assertEquals(8.0, ratings.current(film).rating)
        simkl.fail = null
        advanceTimeBy(61_000)
        assertEquals(listOf<Int?>(8), simkl.got)
        assertEquals("the other one is not told twice", listOf<Int?>(8), trakt.got)
        assertTrue(store.all.value!!.values.single().waiting.isEmpty())
    }

    @Test
    fun `only the last rating is sent later, and a service that never answers is given up`() = runTest {
        val ratings = ratings(simkl)
        simkl.fail = IOException("down")
        ratings.rate(film, 5)
        ratings.rate(film, 9)
        repeat(TrackingRatings.MAX_TRIES) { ratings.retry() }
        ratings.retry()
        assertTrue(store.all.value!!.values.single().waiting.isEmpty())
        ratings.rate(film, 4)
        simkl.fail = null
        ratings.rate(film, 7)
        assertEquals(listOf<Int?>(7), simkl.got)
        assertEquals(7.0, ratings.current(film).rating)
    }

    @Test
    fun `a service that hangs does not hold the viewer up`() = runTest {
        val ratings = ratings(trakt, simkl)
        simkl.hang = true
        val before = currentTime
        assertTrue(TrackingProviderId.SIMKL in ratings.rate(film, 8))
        assertTrue(currentTime - before <= 5_000)
        assertEquals(8.0, ratings.current(film).rating)
        assertEquals(listOf<Int?>(8), trakt.got)
    }

    @Test
    fun `taking a rating back takes it back everywhere`() = runTest {
        val ratings = ratings(trakt, simkl)
        ratings.rate(film, 8)
        trakt.there = 8.0
        simkl.isAuthenticated.value = true
        ratings.rate(film, null)
        assertEquals(listOf(8, null), trakt.got)
        assertEquals(listOf(8, null), simkl.got)
        // The account's own copy here can be a few minutes old.
        assertNull(ratings.current(film).rating)
        advanceTimeBy(TrackingRatings.CATCH_UP_MS + 1)
        assertEquals("rated again on the website", 8.0, ratings.current(film).rating)
    }

    @Test
    fun `a rating from a service shows until the viewer gives one here`() = runTest {
        val ratings = ratings(trakt, simkl)
        simkl.there = 6.0
        assertEquals(6.0, ratings.current(film).rating)
        ratings.rate(film, 9)
        assertEquals(9.0, ratings.current(film).rating)
    }

    @Test
    fun `a service signed out meanwhile gets it once it is back`() = runTest {
        val ratings = ratings(trakt)
        trakt.fail = IOException("down")
        ratings.rate(film, 8)
        trakt.fail = null
        trakt.isAuthenticated.value = false
        ratings.retry()
        assertTrue(trakt.got.isEmpty())
        trakt.isAuthenticated.value = true
        ratings.retry()
        assertEquals(listOf<Int?>(8), trakt.got)
    }
}
