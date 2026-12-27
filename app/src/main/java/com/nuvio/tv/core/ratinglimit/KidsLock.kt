package com.nuvio.tv.core.ratinglimit

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ProfileLockStateDataStore
import com.nuvio.tv.domain.model.UserProfile
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** On a kids profile, settings, addons and the list of sources open with the main profile's PIN. */
@Singleton
class KidsLock @Inject constructor(
    private val limits: RatingLimitGate,
    private val profiles: ProfileManager,
    private val locks: ProfileLockStateDataStore,
    private val clock: Clock
) {
    /** Counts on while the TV sleeps, so waking it does not leave settings open. */
    class Clock @Inject constructor() {
        fun now(): Long = android.os.SystemClock.elapsedRealtime()
    }

    private var openFor: Int? = null
    private var openAt = 0L
    private var pagesOpen = 0

    /** Whose PIN is needed now, or null when nothing is locked. Without a PIN there is nothing to ask for. */
    suspend fun owner(): UserProfile? {
        if (!isKids() || isOpen()) return null
        return ownerWithPin(locks.pinEnabled.first())
    }

    /** The same question for code that cannot wait; [pins] says which profiles have one. */
    fun isLocked(pins: Map<Int, Boolean>): Boolean = isKids() && !isOpen() && ownerWithPin(pins) != null

    /** Whether something a kids profile must not reach by itself can be offered: only behind a PIN that exists. */
    fun canOffer(pins: Map<Int, Boolean>): Boolean = !isKids() || ownerWithPin(pins) != null

    private fun ownerWithPin(pins: Map<Int, Boolean>): UserProfile? =
        profiles.profiles.value.firstOrNull { it.isPrimary }?.takeIf { pins[it.id] == true }

    fun isKids(): Boolean = limits.activeLimit() == RatingLimit.KIDS

    @Synchronized
    fun open() {
        openFor = profiles.activeProfileId.value
        openAt = clock.now()
    }

    /** While someone is in a page the PIN opened nothing locks; the time runs from when they leave the last one. */
    @Synchronized
    fun entered() {
        pagesOpen++
    }

    @Synchronized
    fun left() {
        pagesOpen = (pagesOpen - 1).coerceAtLeast(0)
        openAt = clock.now()
    }

    @Synchronized
    private fun isOpen(): Boolean = openFor == profiles.activeProfileId.value && (pagesOpen > 0 || clock.now() - openAt < STAYS_OPEN_MS)

    private companion object {
        /** Long enough to go from settings to addons and back, short enough to hand the remote over. */
        const val STAYS_OPEN_MS = 60_000L
    }
}
