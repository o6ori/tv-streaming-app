package com.nuvio.tv.core.util

import android.content.Context
import com.nuvio.tv.MainActivity
import com.nuvio.tv.core.debrid.DebridStreamPresentation
import com.nuvio.tv.core.debrid.DirectDebridResolver
import com.nuvio.tv.core.debrid.DirectDebridStreamPreparer
import com.nuvio.tv.core.debrid.ThumbnailCopyDebrid
import com.nuvio.tv.core.health.AddonHealthStore
import com.nuvio.tv.core.player.FrameRateUtils
import com.nuvio.tv.core.player.SubtitleFileCache
import com.nuvio.tv.core.player.TrailerPlayerPool
import com.nuvio.tv.core.stream.PrefetchSelectionSupplier
import com.nuvio.tv.core.streamrules.DeviceFactsSource
import com.nuvio.tv.core.streamrules.StreamRulesSource
import com.nuvio.tv.core.streams.StreamBadgePresentation
import com.nuvio.tv.core.streams.YouTubeStreamResolver
import com.nuvio.tv.core.sync.ProfileSyncService
import com.nuvio.tv.core.tmdb.LocalizedTitleLookup
import com.nuvio.tv.core.tmdb.TmdbKey
import com.nuvio.tv.core.tracking.TrackingProgressRefreshCoordinator
import com.nuvio.tv.core.tracking.TrackingRatings
import com.nuvio.tv.core.tracking.TrackingScrobbleCoordinator
import com.nuvio.tv.data.floppy.FloppyAuthStore
import com.nuvio.tv.data.local.AddonPreferences
import com.nuvio.tv.data.local.AuthSessionNoticeDataStore
import com.nuvio.tv.data.local.BingeGroupCacheDataStore
import com.nuvio.tv.data.local.EpisodeShuffleStore
import com.nuvio.tv.data.local.ExperienceModeDataStore
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.ProfileLockStateDataStore
import com.nuvio.tv.data.local.StreamBadgeSettingsDataStore
import com.nuvio.tv.data.local.StreamLinkCacheDataStore
import com.nuvio.tv.data.local.TrailerSettingsDataStore
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.data.mediaserver.ServerEpisodeStates
import com.nuvio.tv.data.mediaserver.ServerPlayback
import com.nuvio.tv.data.mediaserver.ServerRepository
import com.nuvio.tv.data.mediaserver.ServerStreams
import com.nuvio.tv.data.repository.AuthDiagnosticReportRepository
import com.nuvio.tv.data.repository.ImdbEpisodeRatingsRepository
import com.nuvio.tv.data.repository.TraktCommentsService
import com.nuvio.tv.data.repository.TraktRelatedService
import com.nuvio.tv.data.simkl.SimklRelatedService
import com.nuvio.tv.data.simkl.SimklSyncRepository
import com.nuvio.tv.data.simkl.SimklTrackingHistoryWriter
import com.nuvio.tv.data.trailer.TrailerService
import com.nuvio.tv.data.trakt.TraktSyncRepository
import com.nuvio.tv.data.wetrakr.WeTrakrRelatedService
import com.nuvio.tv.data.wetrakr.WeTrakrSyncRepository
import com.nuvio.tv.domain.model.ShuffleSurface
import com.nuvio.tv.domain.model.countryToLanguageCode
import com.nuvio.tv.domain.repository.StreamRepository
import com.nuvio.tv.domain.repository.SubtitleRepository
import com.nuvio.tv.ui.screens.home.CalendarComingUpSource
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Named
import retrofit2.Retrofit

/**
 * Builds, beside the screen thread, what it is about to need for the first picture. Only parts that may be built on
 * any thread and that never ask for one another in a circle: the screen thread waits for whichever is half built.
 */
object StartWarmUp {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Parts {
        fun addonRetrofit(): Retrofit
        @Named("tmdb") fun tmdbRetrofit(): Retrofit
        @Named("trakt") fun traktRetrofit(): Retrofit
        fun playerSettings(): PlayerSettingsDataStore
        fun signInNotices(): AuthSessionNoticeDataStore
        fun deviceFacts(): DeviceFactsSource
        fun floppySignIn(): FloppyAuthStore
        fun addonPreferences(): AddonPreferences
        fun mediaServers(): ServerRepository
        fun weTrakrSync(): WeTrakrSyncRepository
        fun simklSync(): SimklSyncRepository
        fun traktSync(): TraktSyncRepository
        fun signInReports(): AuthDiagnosticReportRepository
    }

    /** What the title page and settings ask for that Home has not built yet. */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface NextParts {
        fun imdbRatings(): ImdbEpisodeRatingsRepository
        fun streams(): StreamRepository
        fun titleTrailers(): TrailerService
        fun trailerSettings(): TrailerSettingsDataStore
        fun comments(): TraktCommentsService
        fun traktRelated(): TraktRelatedService
        fun simklRelated(): SimklRelatedService
        fun weTrakrRelated(): WeTrakrRelatedService
        fun simklHistory(): SimklTrackingHistoryWriter
        fun streamChoice(): PrefetchSelectionSupplier
        fun addonHealth(): AddonHealthStore
        fun progressRefresh(): TrackingProgressRefreshCoordinator
        fun streamBadges(): StreamBadgeSettingsDataStore
        fun serverEpisodes(): ServerEpisodeStates
        fun comingUp(): CalendarComingUpSource
        fun titleLookup(): LocalizedTitleLookup
        fun ratings(): TrackingRatings
        fun episodeShuffle(): EpisodeShuffleStore
        fun watchedSeries(): WatchedSeriesStateHolder
        fun profileSync(): ProfileSyncService
        fun experienceMode(): ExperienceModeDataStore
        fun linkCache(): StreamLinkCacheDataStore
        fun badges(): StreamBadgePresentation
        fun releaseGroups(): BingeGroupCacheDataStore
        fun scrobbles(): TrackingScrobbleCoordinator
        fun debridLinks(): DirectDebridResolver
        fun debridPreparer(): DirectDebridStreamPreparer
        fun debridNames(): DebridStreamPresentation
        fun youTube(): YouTubeStreamResolver
        fun subtitles(): SubtitleRepository
        fun subtitleFiles(): SubtitleFileCache
        fun serverStreams(): ServerStreams
        fun serverPlayback(): ServerPlayback
        fun thumbnailCopies(): ThumbnailCopyDebrid
        fun streamRules(): StreamRulesSource
        fun profileLocks(): ProfileLockStateDataStore
        fun trailerPlayers(): TrailerPlayerPool
    }

    fun start(app: Context) {
        beside("screen",
            { Class.forName(MainActivity::class.java.name, true, app.classLoader) },
            { FrameRateUtils.initFrameRateCachePersistence(app) },
        )
        beside("checks", *checked(app, CHECKED_AT_START))
        beside("network", *networkParts(app))
        beside("stores", *storeParts(app))
        beside("sync", *syncParts(app))
    }

    internal fun networkParts(app: Context): Array<() -> Any?> = arrayOf(
        { parts(app).addonRetrofit() },
        { parts(app).tmdbRetrofit() },
        { parts(app).traktRetrofit() },
        { parts(app).signInReports() },
    )

    internal fun storeParts(app: Context): Array<() -> Any?> = arrayOf(
        { TmdbKey.value },
        { parts(app).playerSettings() },
        { parts(app).signInNotices() },
        { parts(app).deviceFacts() },
        { parts(app).floppySignIn() },
        { parts(app).addonPreferences() },
    )

    internal fun syncParts(app: Context): Array<() -> Any?> = arrayOf(
        { parts(app).weTrakrSync() },
        { parts(app).simklSync() },
        { parts(app).traktSync() },
        { parts(app).mediaServers() },
    )

    /** Once Home stands still: the first title and settings page then open without building these on the screen thread. */
    fun nextPages(app: Context) {
        if (!nextPagesStarted.compareAndSet(false, true)) return
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            nextPageParts(app).forEach { part -> runCatching { part() } }
        }, "arc-warm-next").start()
    }

    private val nextPagesStarted = AtomicBoolean()

    /**
     * Classes that mention something newer than Android 9 can't be checked when the app is installed. Android then checks
     * them at first use, up to 50 ms each on a small stick, and whoever asks first waits. They hold no state of their own.
     * Named by the class itself, not in quotes: the released app has other names.
     */
    private val CHECKED_AT_START get() = listOf(
        com.nuvio.tv.data.repository.ArcHeartbeat::class.java,
        com.nuvio.tv.data.repository.ArcDeadProcessLog::class.java,
        androidx.compose.ui.graphics.BlendModeColorFilter::class.java,
        com.nuvio.tv.core.report.PlaybackRecorder::class.java,
        com.nuvio.tv.ui.v2.components.ObsidianLive::class.java,
        com.nuvio.tv.ui.v2.components.LiquidLens::class.java,
    )
    private val CHECKED_BEFORE_A_TITLE get() = listOf(
        com.nuvio.tv.ui.screens.player.AudioCapabilityReport::class.java,
        com.nuvio.tv.ui.screens.player.AudioOutputRouteDetector::class.java,
    )

    internal fun checked(app: Context, classes: List<Class<*>>): Array<() -> Any?> =
        classes.map { type -> { Class.forName(type.name, true, app.classLoader) } }.toTypedArray()

    internal fun nextPageParts(app: Context): Array<() -> Any?> {
        val next = EntryPointAccessors.fromApplication(app, NextParts::class.java)
        return arrayOf(
            next::imdbRatings,
            next::streams,
            next::titleTrailers,
            next::trailerSettings,
            next::comments,
            next::traktRelated,
            next::simklRelated,
            next::weTrakrRelated,
            next::simklHistory,
            next::streamChoice,
            next::addonHealth,
            next::progressRefresh,
            next::streamBadges,
            next::serverEpisodes,
            { next.comingUp().warmUp() },
            next::titleLookup,
            next::ratings,
            next::episodeShuffle,
            next::watchedSeries,
            next::profileSync,
            next::experienceMode,
            next::linkCache,
            next::badges,
            next::releaseGroups,
            next::scrobbles,
            next::debridLinks,
            next::debridPreparer,
            next::debridNames,
            next::youTube,
            next::subtitles,
            next::subtitleFiles,
            next::serverStreams,
            next::serverPlayback,
            next::thumbnailCopies,
            next::streamRules,
            next::profileLocks,
            *checked(app, CHECKED_BEFORE_A_TITLE),
            { countryToLanguageCode("japan") },
            { ShuffleSurface.entries },
            { next.trailerPlayers().warmUp() },
        )
    }

    private fun parts(app: Context) = EntryPointAccessors.fromApplication(app, Parts::class.java)

    /** A part that fails here is built again, and reports its failure, where it is first asked for. */
    private fun beside(name: String, vararg work: () -> Any?) {
        Thread({ work.forEach { part -> runCatching { part() } } }, "arc-warm-$name").start()
    }
}
