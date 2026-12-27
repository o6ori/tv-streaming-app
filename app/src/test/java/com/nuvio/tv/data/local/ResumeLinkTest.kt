package com.nuvio.tv.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.streamrules.SourcePin
import com.nuvio.tv.ui.screens.player.ReusedLinkRefresh
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Going on with a title: the link of the last time plays at once while it is fresh, and is renewed when it is not. */
@RunWith(RobolectricTestRunner::class)
class ResumeLinkTest {
    private val memory = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = transform(data.value).also { data.value = it }
    }
    private val links = StreamLinkCacheDataStore(
        mockk { every { get(any(), any()) } returns memory },
        mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }
    )
    private val day = PlayerSettings().streamReuseLastLinkCacheHours * 3_600_000L

    private suspend fun save() = links.save(
        "movie|tt1", "https://cdn/film.mkv", "AIOStreams", emptyMap(), filename = "Film.2016.1080p.WEB-DL.H.264-FLUX.mkv", addonName = "AIOStreams"
    )

    @Test
    fun `it is on for everyone who never turned it off`() {
        assertTrue(PlayerSettings().streamReuseLastLinkEnabled)
    }

    @Test
    fun `a fresh link is there at once`() = runBlocking {
        save()
        assertEquals("https://cdn/film.mkv", links.getValid("movie|tt1", day)?.url)
    }

    @Test
    fun `an old link is forgotten, so the source is asked again`() = runBlocking {
        save()
        memory.edit { prefs ->
            val key = stringPreferencesKey(prefs.asMap().keys.single().name)
            prefs[key] = JSONObject(prefs[key]!!).put("cachedAtMs", System.currentTimeMillis() - day - 1).toString()
        }
        assertNull(links.getValid("movie|tt1", day))
        assertTrue(memory.data.value.asMap().isEmpty())
    }

    @Test
    fun `a dead link counts as one to renew, whatever the service answers`() {
        for (code in listOf(401, 403, 404, 410)) assertTrue("$code", ReusedLinkRefresh.isLinkError(code, deadSource = false))
        assertTrue(ReusedLinkRefresh.isLinkError(null, deadSource = true))
    }

    @Test
    fun `a source pinned since then goes ahead of the saved link`() = runBlocking {
        save()
        val saved = links.getValid("movie|tt1", day)
        assertNotNull(saved)
        assertTrue(SourcePin("FLUX", "AIOStreams", 1080).fits(saved!!))
        assertFalse(SourcePin("NTb", "AIOStreams", 1080).fits(saved))
    }
}
