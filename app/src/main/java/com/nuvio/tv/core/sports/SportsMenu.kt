package com.nuvio.tv.core.sports

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.ratinglimit.KidsLock
import com.nuvio.tv.core.ratinglimit.RatingLimitGate
import com.nuvio.tv.data.local.ProfileLockStateDataStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Whether Sports is in the menu: only with a link or a key for games, and for kids only where a PIN stands in front of it. */
@Singleton
class SportsMenu @Inject constructor(
    links: SportsLinks,
    profiles: ProfileManager,
    limits: RatingLimitGate,
    locks: ProfileLockStateDataStore,
    lock: KidsLock,
    scores: ScoreSettings
) {
    val shown: Flow<Boolean> = combine(
        links.all, scores.hasKey, profiles.activeProfileId, limits.limits, locks.pinEnabled
    ) { all, hasKey, _, _, pins ->
        (all.isNotEmpty() || hasKey) && lock.canOffer(pins)
    }.distinctUntilChanged()
}
