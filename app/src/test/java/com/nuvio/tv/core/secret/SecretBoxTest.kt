package com.nuvio.tv.core.secret

import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.core.backup.BackupValue
import com.nuvio.tv.core.backup.opened
import com.nuvio.tv.core.backup.sealed
import com.nuvio.tv.core.logging.redactLinksForLog
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import io.mockk.every
import io.mockk.mockk
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretBoxTest {
    private val torboxKey = "1b4e28ba-2fa1-11d2-883f-0016d3cca427"
    private fun key(fill: Int): SecretKey = SecretKeySpec(ByteArray(16) { fill.toByte() }, "AES")
    private fun box(fill: Int = 1) = SecretBox { key(fill) }

    @Test
    fun `a sealed key does not show and opens again after a restart`() {
        val sealed = box().seal(torboxKey)
        assertFalse(torboxKey in sealed)
        assertEquals(torboxKey, box().open(sealed))
        assertNotEquals(sealed, box().seal(torboxKey))
    }

    @Test
    fun `an unsealed key still works and another box's key reads as none`() {
        assertEquals("plain", box().open("plain"))
        assertEquals("", box().open(null))
        assertEquals("", box(2).open(box(1).seal(torboxKey)))
        assertEquals("", box().open("sealed1:garbage"))
    }

    @Test
    fun `the service still works on a box whose secure storage is broken`() {
        val broken = SecretBox { error("no keystore") }
        assertEquals(torboxKey, broken.open(broken.seal(torboxKey)))
    }

    @Test
    fun `the TorBox key is saved sealed and read back as typed`() = runBlocking {
        val store = TestPreferencesStore()
        val settings = DebridSettingsDataStore(
            mockk<ProfileDataStoreFactory> { every { get(any(), any()) } returns store },
            mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }
        ).also { it.secrets = box() }

        settings.setTorboxApiKey(" $torboxKey ")

        assertTrue(SecretBox.isSealed(store.value[stringPreferencesKey("torbox_api_key")].orEmpty()))
        val read = settings.settings.first()
        assertEquals(torboxKey, read.torboxApiKey)
        assertEquals("torbox", read.preferredResolverProviderId)
        settings.setTorboxApiKey("")
        assertEquals("", settings.settings.first().torboxApiKey)
        assertEquals("", settings.settings.first().preferredResolverProviderId)
    }

    @Test
    fun `a backup carries the key itself and a restore seals it for the new box`() {
        val saved = mapOf("torbox_api_key" to BackupValue.Text(box(1).seal(torboxKey)))
        val inBackup = saved.opened("debrid_settings", box(1))
        assertEquals(BackupValue.Text(torboxKey), inBackup["torbox_api_key"])
        val restored = inBackup.sealed("debrid_settings", box(2)).getValue("torbox_api_key") as BackupValue.Text
        assertTrue(SecretBox.isSealed(restored.value))
        assertEquals(torboxKey, box(2).open(restored.value))
        assertEquals(saved, saved.opened("player_settings", box(1)))
    }

    @Test
    fun `a log line shows neither the TorBox key nor the private part of a link`() {
        listOf(
            "GET https://api.torbox.app/v1/api/torrents/requestdl?token=$torboxKey&torrent_id=5",
            "failed: https://addon.example/torbox=$torboxKey/stream/movie/tt1.json",
            "play https://store-1.tb-cdn.st/dld/$torboxKey?token=abc123"
        ).forEach { line ->
            val logged = line.redactLinksForLog()
            assertFalse(logged, torboxKey in logged || "abc123" in logged)
        }
    }
}
