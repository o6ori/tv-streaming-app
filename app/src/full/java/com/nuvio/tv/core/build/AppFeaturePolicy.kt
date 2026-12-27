package com.nuvio.tv.core.build

import com.nuvio.tv.BuildConfig

object AppFeaturePolicy {
    val pluginsEnabled: Boolean = false
    /** Only a build that knows its own repository looks for updates. */
    val inAppUpdatesEnabled: Boolean = BuildConfig.UPDATE_REPO.isNotBlank()
    val inAppTrailerPlaybackEnabled: Boolean = true
    val youTubeTrailerPlaybackEnabled: Boolean = true
    val externalTrailerPlaybackEnabled: Boolean = true
    val supportNuvioEnabled: Boolean = false
    val trailerPlaybackMode: TrailerPlaybackMode = TrailerPlaybackMode.IN_APP
    val imdbRatingLogoEnabled: Boolean = true
}
