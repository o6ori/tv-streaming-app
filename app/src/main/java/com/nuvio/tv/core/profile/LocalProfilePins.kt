package com.nuvio.tv.core.profile

import com.nuvio.tv.core.sync.SetProfilePinResult
import com.nuvio.tv.data.remote.supabase.SupabaseProfilePinVerifyResult
import javax.inject.Inject
import javax.inject.Singleton

/** Profile PINs when there is no account: set, checked and taken away on this TV alone. Only a salted hash is kept. */
@Singleton
class LocalProfilePins @Inject constructor(private val store: OfflinePinStore) {

    fun isSet(profileId: Int): Boolean = store.isSet(profileId)

    /** A PIN that is there already is asked for first, and wrong ones count like anywhere else. */
    fun set(profileId: Int, pin: String, currentPin: String?): SetProfilePinResult {
        if (!opens(profileId, currentPin)) return SetProfilePinResult.CurrentPinRequired
        store.remember(profileId, pin)
        return SetProfilePinResult.Success
    }

    fun clear(profileId: Int, currentPin: String?): Boolean {
        if (!opens(profileId, currentPin)) return false
        store.forget(profileId)
        return true
    }

    fun verify(profileId: Int, pin: String): SupabaseProfilePinVerifyResult = when (val answer = store.check(profileId, pin)) {
        // No PIN on this TV, so nothing is locked.
        OfflinePinVault.Answer.NoCopy, OfflinePinVault.Answer.Unlocked -> SupabaseProfilePinVerifyResult(unlocked = true, retryAfterSeconds = 0)
        is OfflinePinVault.Answer.Refused -> SupabaseProfilePinVerifyResult(unlocked = false, retryAfterSeconds = answer.retryAfterSeconds)
    }

    private fun opens(profileId: Int, pin: String?): Boolean =
        !isSet(profileId) || (!pin.isNullOrBlank() && verify(profileId, pin).unlocked)
}
