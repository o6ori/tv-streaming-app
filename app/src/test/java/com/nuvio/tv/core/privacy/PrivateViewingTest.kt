package com.nuvio.tv.core.privacy

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackerMarkRetry
import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.core.tracking.TrackingMediaKind
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.core.tracking.TrackingProviderRegistry
import com.nuvio.tv.core.tracking.TrackingScrobbleAction
import com.nuvio.tv.core.tracking.TrackingScrobbleCoordinator
import com.nuvio.tv.core.tracking.TrackingScrobbleEvent
import com.nuvio.tv.core.tracking.TrackingScrobbler
import com.nuvio.tv.data.local.SearchHistoryDataStore
import com.nuvio.tv.data.local.StreamLinkCacheDataStore
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class Memory : DataStore<Preferences> {
    override val data = MutableStateFlow(emptyPreferences())
    override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
        transform(data.value).also { data.value = it }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PrivateViewingTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val active = MutableStateFlow(1)
    private val profiles = mockk<ProfileManager> { every { activeProfileId } returns active }
    private fun privateViewing() = PrivateViewing(context, profiles, CoroutineScope(Dispatchers.Unconfined))
    private val private = privateViewing()

    private val film = TrackingScrobbleEvent(
        media = TrackingMediaReference(kind = TrackingMediaKind.MOVIE, ids = TrackingExternalIds(imdb = "tt0111161")),
        progressPercent = 95.0
    )

    @Test
    fun `it belongs to one profile and outlives a restart`() {
        assertFalse(private.now)
        private.set(true)
        assertTrue(private.now)
        assertTrue(private.on.value)
        active.value = 2
        assertFalse(private.now)
        assertFalse(private.on.value)
        active.value = 1
        assertTrue(privateViewing().now)
        private.set(false)
        assertFalse(privateViewing().now)
    }

    @Test
    fun `no tracker hears of a film once it is on, also in the middle, and older marks are left alone`() = runBlocking {
        val tracker = mockk<TrackingScrobbler>(relaxed = true)
        val retry = mockk<TrackerMarkRetry>(relaxed = true)
        val registry = mockk<TrackingProviderRegistry> { every { connectedScrobblers() } returns listOf(tracker) }
        val coordinator = TrackingScrobbleCoordinator(registry, { retry }, private)
        coordinator.scrobble(TrackingScrobbleAction.START, film)
        private.set(true)
        coordinator.scrobble(TrackingScrobbleAction.STOP, film)
        coordinator.scrobbleStopWhenLeftPaused(film)
        coordinator.scrobbleSeekRestart(film) { film }
        coordinator.preparePlayback(film.media)
        coVerify(exactly = 1) { tracker.scrobble(any(), any()) }
        coVerify(exactly = 0) { tracker.preparePlayback(any(), any()) }
        verify(exactly = 0) { retry.noteStop(any(), any(), any()) }
    }

    @Test
    fun `searches and links are not kept while it is on`() = runBlocking {
        val stores = Memory()
        val searches = SearchHistoryDataStore(mockk { every { get(any(), any()) } returns stores }, profiles, private)
        val kept = Memory()
        val links = StreamLinkCacheDataStore(mockk { every { get(any(), any()) } returns kept }, profiles, private)
        suspend fun watch(name: String) {
            searches.saveRecentSearch(name)
            links.save(name, "https://cdn/$name.mkv", "Addon", emptyMap())
        }
        watch("dune")
        private.set(true)
        watch("secret")
        assertEquals(listOf("dune"), searches.recentSearches.first())
        assertNotNull(links.getValid("dune", 60_000))
        assertNull(links.getValid("secret", 60_000))
    }
}
