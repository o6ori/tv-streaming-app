package com.nuvio.tv.core.backup

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.runtime.AppRestarter
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.domain.model.UserProfile
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val PIN = "246810"

/** Saves real stores to a file and brings them back, as the phone page does. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class BackupFullRoundTripTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val factory = ProfileDataStoreFactory(context)
    private val restarter = mockk<AppRestarter> { every { restart() } returns true }
    private val profiles = mockk<ProfileManager>(relaxed = true) {
        every { profiles } returns MutableStateFlow(listOf(UserProfile(1, "Alex", "#fff"), UserProfile(2, "Kids", "#000")))
    }
    private var lastFile = ""
    private val files = mockk<BackupFiles> {
        every { save(any(), any(), any()) } answers { lastFile = firstArg(); SavedBackup("1", "backup.json", 1L, 1L) }
    }
    private val manager = BackupManager(
        context,
        BackupStores(context, factory, profiles, mockk(relaxed = true) { every { isAuthenticated } returns false },
            mockk(relaxed = true), mockk(relaxed = true), dagger.Lazy { mockk(relaxed = true) }),
        files, restarter, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), emptySet()
    )
    private val theme = stringPreferencesKey("poster_label_mode")
    private val service = stringPreferencesKey("all_debrid_api_key")
    private val hidden = stringPreferencesKey("hidden_titles")

    @Before
    fun fill() = put("large", "service-key", "[one]", 3, "tmdb-key")

    @After
    fun clear() { File(context.filesDir, "datastore").deleteRecursively() }

    private fun put(label: String, key: String, titles: String, limit: Int, tmdb: String) = kotlinx.coroutines.runBlocking {
        factory.get(1, "layout_settings").edit { it[theme] = label }
        factory.get(1, "debrid_settings").edit { it[service] = key }
        factory.get(2, "hidden_titles").edit { it[hidden] = titles }
        context.getSharedPreferences("arc_rating_limit", 0).edit().putInt("p2", limit).commit()
        context.getSharedPreferences("tmdb_key", 0).edit().putString("own", tmdb).commit()
        Unit
    }

    private suspend fun now() = listOf(
        factory.get(1, "layout_settings").data.first()[theme],
        factory.get(1, "debrid_settings").data.first()[service],
        factory.get(2, "hidden_titles").data.first()[hidden],
        context.getSharedPreferences("arc_rating_limit", 0).getInt("p2", 0),
        context.getSharedPreferences("tmdb_key", 0).getString("own", null)
    )

    private val saved = listOf("large", "service-key", "[one]", 3, "tmdb-key")
    private val changed = listOf("small", "other-key", "[two]", 9, "other-tmdb")
    private fun change() = put("small", "other-key", "[two]", 9, "other-tmdb")
    private suspend fun textOfBackUp(pin: String?): String { manager.backUp(pin); return lastFile }

    @Test
    fun `everything comes back`() = runTest {
        val text = textOfBackUp(PIN)
        change()
        assertTrue(manager.receive(text))
        manager.restore(manager.received.value!!, BackupPart.entries.toSet(), emptySet(), PIN)
        assertEquals(saved, now())
        verify(exactly = 1) { restarter.restart() }
    }

    @Test
    fun `keys are in the file only with a PIN, and closed`() = runTest {
        val open = textOfBackUp(null)
        val closed = textOfBackUp(PIN)
        listOf(open, closed).forEach { text ->
            assertFalse(text.contains("service-key"))
            assertFalse(text.contains("tmdb-key"))
        }
        assertNull(BackupFormat.decode(open).sealedSecrets)
        assertTrue(BackupFormat.decode(closed).sealedSecrets != null)
        change()
        manager.restore(BackupFormat.decode(open), BackupPart.entries.toSet(), emptySet(), null)
        assertEquals(listOf("large", "other-key", "[one]", 3, "other-tmdb"), now())
    }

    @Test
    fun `no key or link typed on the phone is ever readable in the file, and a PIN brings all of them back`() = runTest {
        val typed = listOf("sports_links" to "links", "sports_score_key" to "own", "dogdie_key" to "own", "tracker_apps" to "trakt_id")
        fun write(what: (String) -> String) = typed.forEach { (store, name) ->
            context.getSharedPreferences(store, 0).edit().putString(name, what(store)).commit()
        }
        write { "typed-in-$it" }
        val open = textOfBackUp(null)
        val closed = textOfBackUp(PIN)
        listOf(open, closed).forEach { assertFalse(it.contains("typed-in-")) }
        write { "changed" }
        manager.restore(BackupFormat.decode(closed), BackupPart.entries.toSet(), emptySet(), PIN)
        typed.forEach { (store, name) ->
            val now = context.getSharedPreferences(store, 0).getString(name, null)
            assertEquals(store, "typed-in-$store", com.nuvio.tv.core.secret.SecretBox.device.open(now))
        }
    }

    @Test
    fun `a damaged or newer file changes nothing`() = runTest {
        val text = textOfBackUp(PIN)
        change()
        listOf(text.take(text.length / 2), "", "[]", text.replaceFirst(Regex("\"version\"\\s*:\\s*\\d+"), "\"version\":99")).forEach {
            assertFalse(manager.receive(it))
            assertNull(manager.received.value)
        }
        // Whole as a file, but the closed part was altered.
        val document = BackupFormat.decode(text)
        val broken = document.copy(sealedSecrets = document.sealedSecrets!!.copy(data = "AAAA" + document.sealedSecrets!!.data.drop(4)))
        assertThrows(Exception::class.java) {
            kotlinx.coroutines.runBlocking { manager.restore(broken, BackupPart.entries.toSet(), emptySet(), PIN) }
        }
        assertThrows(Exception::class.java) {
            kotlinx.coroutines.runBlocking { manager.restore(document, BackupPart.entries.toSet(), emptySet(), "111111") }
        }
        assertEquals(changed, now())
        verify(exactly = 0) { restarter.restart() }
    }
}
