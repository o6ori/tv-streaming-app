package com.nuvio.tv.core.di

import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import com.nuvio.tv.core.tracking.TrackingHistoryWriter
import com.nuvio.tv.core.tracking.TrackingProvider
import com.nuvio.tv.core.tracking.TrackingRatingProvider
import com.nuvio.tv.data.anilist.AniListHistoryWriter
import com.nuvio.tv.data.anilist.AniListRatings
import com.nuvio.tv.data.anilist.AniListTokenFile
import com.nuvio.tv.data.anilist.AniListTrackingProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class AniListModule {
    @Binds @IntoSet
    abstract fun provider(provider: AniListTrackingProvider): TrackingProvider

    @Binds @IntoSet
    abstract fun history(writer: AniListHistoryWriter): TrackingHistoryWriter

    @Binds @IntoSet
    abstract fun ratings(provider: AniListRatings): TrackingRatingProvider

    @Binds @IntoSet
    abstract fun credentials(kept: AniListTokenFile): ProfileScopedCredentialStore
}
