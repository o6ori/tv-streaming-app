package com.nuvio.tv.ui.screens.phonesetup

import com.nuvio.tv.core.debrid.DebridProviders
import com.nuvio.tv.core.profile.OfflinePinStore
import com.nuvio.tv.core.profile.PinAskStore
import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.data.local.ProfileLockStateDataStore
import java.security.MessageDigest
import javax.inject.Inject

/**
 * Takes a forgotten PIN away from whoever can paste a debrid key of the main profile. Settings show only the end of a
 * key, so a child in front of the TV cannot do it. The TMDB key does not count: every profile can put in one of its own.
 */
class ForgottenPin @Inject constructor(
    private val debrid: DebridSettingsDataStore,
    private val pins: OfflinePinStore,
    private val locks: ProfileLockStateDataStore,
    private val asks: PinAskStore
) {
    suspend fun reset(profileId: Int, pasted: String): Boolean {
        val settings = debrid.settingsFor(MAIN_PROFILE)
        if (DebridProviders.all().none { same(settings.apiKeyFor(it.id), pasted.trim()) }) return false
        pins.forget(profileId)
        asks.forgetProfile(profileId)
        locks.setPinEnabled(profileId, false)
        return true
    }

    private fun same(saved: String, pasted: String): Boolean =
        saved.length >= SHORTEST_KEY && MessageDigest.isEqual(saved.toByteArray(), pasted.toByteArray())

    private companion object {
        const val MAIN_PROFILE = 1
        const val SHORTEST_KEY = 12
    }
}
