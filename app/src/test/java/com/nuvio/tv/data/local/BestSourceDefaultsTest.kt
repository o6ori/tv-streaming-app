package com.nuvio.tv.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Play starts the best source unless the viewer chose otherwise. */
class BestSourceDefaultsTest {
    private class MemoryStore(start: Preferences) : DataStore<Preferences> {
        override val data = MutableStateFlow(start)
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private fun with(saved: Preferences, check: suspend (PlayerSettingsDataStore) -> Unit) = runBlocking {
        val manager = mockk<ProfileManager>()
        every { manager.activeProfileId } returns MutableStateFlow(1)
        val factory = mockk<ProfileDataStoreFactory>()
        val store = MemoryStore(saved)
        every { factory.get(any(), "player_settings") } returns store
        val settings = PlayerSettingsDataStore(factory, manager, mockk(relaxed = true))
        try {
            check(settings)
        } finally {
            val scope = PlayerSettingsDataStore::class.java.getDeclaredField("ioScope").apply { isAccessible = true }
            (scope.get(settings) as CoroutineScope).cancel()
        }
    }

    @Test
    fun `nothing chosen means the best source, looked for when a title opens`() = with(emptyPreferences()) {
        val settings = it.playerSettings.first()
        assertEquals(StreamAutoPlayMode.QUALITY_RANK, settings.streamAutoPlayMode)
        assertTrue(settings.speculativeStreamSearchEnabled)
    }

    @Test
    fun `a viewer who chose the list keeps it`() = with(emptyPreferences()) {
        it.setStreamAutoPlayMode(StreamAutoPlayMode.MANUAL)
        it.setSpeculativeStreamSearchEnabled(false)
        val settings = it.playerSettings.first()
        assertEquals(StreamAutoPlayMode.MANUAL, settings.streamAutoPlayMode)
        assertFalse(settings.speculativeStreamSearchEnabled)
    }

    @Test
    fun `a saved way that is no longer known counts as nothing chosen`() =
        with(preferencesOf(stringPreferencesKey("stream_auto_play_mode") to "SOMETHING_OLD")) {
            assertEquals(StreamAutoPlayMode.QUALITY_RANK, it.playerSettings.first().streamAutoPlayMode)
        }
}
