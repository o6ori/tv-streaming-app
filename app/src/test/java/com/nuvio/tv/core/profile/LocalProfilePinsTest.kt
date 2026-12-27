package com.nuvio.tv.core.profile

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.sync.SetProfilePinResult
import com.nuvio.tv.core.tmdb.TmdbKey
import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.data.local.ProfileLockStateDataStore
import com.nuvio.tv.domain.model.DebridSettings
import com.nuvio.tv.ui.screens.phonesetup.ForgottenPin
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val OWN_TMDB_KEY = "0123456789abcdef0123456789abcdef"
private const val KEY = "aBcDeFgHiJkLmNoPqRsT"

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class LocalProfilePinsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = OfflinePinStore(context)
    private val pins = LocalProfilePins(store)

    @Test
    fun `set, wrong, right, and still there after a restart`() {
        assertFalse(pins.isSet(1))
        assertEquals(SetProfilePinResult.Success, pins.set(1, "1234", null))
        assertFalse(pins.verify(1, "0000").unlocked)
        val restarted = LocalProfilePins(OfflinePinStore(context))
        assertTrue(restarted.isSet(1))
        assertTrue(restarted.verify(1, "1234").unlocked)
        assertFalse(restarted.isSet(2))
        assertTrue("no PIN, nothing locked", restarted.verify(2, "9999").unlocked)
    }

    @Test
    fun `changing or removing needs the old one`() {
        pins.set(1, "1234", null)
        assertEquals(SetProfilePinResult.CurrentPinRequired, pins.set(1, "5678", null))
        assertEquals(SetProfilePinResult.CurrentPinRequired, pins.set(1, "5678", "0000"))
        assertFalse(pins.clear(1, "0000"))
        assertTrue(pins.verify(1, "1234").unlocked)
        assertEquals(SetProfilePinResult.Success, pins.set(1, "5678", "1234"))
        assertTrue(pins.clear(1, "5678"))
        assertFalse(pins.isSet(1))
    }

    @Test
    fun `five wrong tries wait thirty seconds, restarting the app does not help`() {
        pins.set(1, "1234", null)
        repeat(4) { assertEquals(0, pins.verify(1, "000$it").retryAfterSeconds) }
        assertEquals(30, pins.verify(1, "0005").retryAfterSeconds)
        val restarted = LocalProfilePins(OfflinePinStore(context)).verify(1, "1234")
        assertFalse(restarted.unlocked)
        assertTrue(restarted.retryAfterSeconds in 25..30)
    }

    @Test
    fun `the PIN itself is written nowhere`() {
        pins.set(1, "8264", null)
        val saved = context.getSharedPreferences("arc_offline_pin", Context.MODE_PRIVATE).all.values.joinToString()
        // salt and hash are hex, so four digits could turn up by chance: look at the parts, not for the digits.
        val parts = saved.substringBefore(',').split(':')
        assertEquals(3, parts.size)
        assertEquals(32, parts[1].length)
        assertEquals(40, parts[2].length)
        pins.set(2, "8264", null)
        assertEquals("another salt each time", 2, context.getSharedPreferences("arc_offline_pin", Context.MODE_PRIVATE).all.values.distinct().size)
    }

    @Test
    fun `a forgotten PIN goes away with a full key and nothing less`() = runBlocking {
        TmdbKey.init(context)
        val debrid = mockk<DebridSettingsDataStore> { coEvery { settingsFor(1) } returns DebridSettings(allDebridApiKey = KEY) }
        val locks = mockk<ProfileLockStateDataStore>(relaxed = true)
        val forgotten = ForgottenPin(debrid, store, locks, PinAskStore(context))
        pins.set(1, "1234", null)
        listOf("", KEY.takeLast(4), KEY.dropLast(1), KEY.lowercase()).forEach { assertFalse(it, forgotten.reset(1, it)) }
        TmdbKey.save(OWN_TMDB_KEY)
        assertFalse("anyone can put in a TMDB key of their own", forgotten.reset(1, OWN_TMDB_KEY))
        TmdbKey.save("")
        assertTrue(pins.isSet(1))
        assertTrue(forgotten.reset(1, " $KEY\n"))
        assertFalse(pins.isSet(1))
        coVerify(exactly = 1) { locks.setPinEnabled(1, false) }
    }
}
