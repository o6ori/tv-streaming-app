package com.nuvio.tv.core.ratinglimit

import com.nuvio.tv.domain.model.UserProfile

/** Whose PIN stands between a viewer and getting rid of a rating limit; null when there is nothing to ask. */
object LimitGuard {
    /** A new profile starts without a limit, so while the main profile has a PIN it decides who gets one. */
    fun toAdd(profiles: List<UserProfile>, hasPin: Map<Int, Boolean>): UserProfile? =
        profiles.firstOrNull { it.isPrimary }?.takeIf { hasPin[it.id] == true }

    fun toDelete(
        profile: UserProfile,
        profiles: List<UserProfile>,
        limits: Map<Int, RatingLimit>,
        hasPin: Map<Int, Boolean>
    ): UserProfile? = if (limits[profile.id] == null) null else toAdd(profiles, hasPin)
}
