package com.nuvio.tv.core.tracking

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.OwnRating
import com.nuvio.tv.data.local.OwnRatings
import com.nuvio.tv.data.local.OwnRatingsStore
import com.nuvio.tv.data.local.TraktSettingsDataStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

interface TrackingRatingProvider {
    val providerId: TrackingProviderId
    val changes: Flow<Any?>

    fun supports(media: TrackingMediaReference): Boolean

    /** The rating on the account, or null when there is none or it is not known here. */
    fun rating(media: TrackingMediaReference): Double?

    suspend fun rate(profileId: Int, media: TrackingMediaReference, rating: Int?): TrackingMutationResult
}

/** [sends] is whether a connected service takes the rating too. */
data class TrackingRatingState(val isAvailable: Boolean = false, val rating: Double? = null, val sends: Boolean = false)

/**
 * The viewer's own ratings. They are kept on this TV, so they need no account, and go to every connected service that
 * takes them. A service that does not answer gets the rating later and holds up none of the others.
 */
@Singleton
class TrackingRatings internal constructor(
    providers: Collection<TrackingRatingProvider>,
    private val trackingProviders: TrackingProviderRegistry,
    private val settings: TraktSettingsDataStore,
    private val profiles: ProfileManager,
    private val own: OwnRatingsStore,
    private val scope: CoroutineScope,
    private val now: () -> Long
) {
    @Inject
    constructor(
        providers: Set<@JvmSuppressWildcards TrackingRatingProvider>,
        trackingProviders: TrackingProviderRegistry,
        settings: TraktSettingsDataStore,
        profiles: ProfileManager,
        own: OwnRatings
    ) : this(providers, trackingProviders, settings, profiles, own, CoroutineScope(SupervisorJob() + Dispatchers.IO), System::currentTimeMillis)

    private val providersById = providers.sortedBy { it.providerId.ordinal }.associateBy(TrackingRatingProvider::providerId)
    private val sending = Mutex()
    private var retryJob: Job? = null

    fun observe(media: TrackingMediaReference): Flow<TrackingRatingState> =
        combine(
            listOf(settings.ratingsOn, own.all) +
                trackingProviders.providers().map(TrackingProvider::isAuthenticated) +
                providersById.values.map(TrackingRatingProvider::changes)
        ) { current(media) }.distinctUntilChanged()

    fun current(media: TrackingMediaReference): TrackingRatingState {
        if (!settings.ratingsOn.value) return TrackingRatingState()
        val services = connected(media)
        val given = own.all.value?.get(media.ratingKey())
        // One taken back counts until the services have caught up; after that a rating there is a newer one.
        val rating = if (given != null && (given.rating != null || given.waiting.isNotEmpty() || now() - given.at < CATCH_UP_MS)) {
            given.rating?.toDouble()
        } else {
            services.firstNotNullOfOrNull { it.rating(media) }
        }
        return TrackingRatingState(isAvailable = true, rating = rating, sends = services.isNotEmpty())
    }

    /** Keeps the rating, or takes it back with null, and gives the services that will get it later. */
    suspend fun rate(media: TrackingMediaReference, rating: Int?): List<TrackingProviderId> = withContext(NonCancellable) {
        require(rating == null || rating in 1..MAX)
        val profileId = profiles.activeProfileId.value
        val key = media.ratingKey()
        val services = connected(media).mapTo(linkedSetOf()) { it.providerId.storageId }
        own.change(profileId) { all ->
            val at = maxOf(now(), (all[key]?.at ?: 0) + 1)
            // A service that is signed out for now still gets the last word later.
            all + (key to OwnRating(media, rating, at, services + all[key]?.waiting.orEmpty()))
        }
        if (services.isEmpty()) return@withContext emptyList()
        val sent = scope.async { send(profileId, key) }
        val waiting = withTimeoutOrNull(ANSWER_WITHIN_MS) { sent.await() } ?: services
        if (waiting.isNotEmpty()) retrySoon()
        waiting.mapNotNull(TrackingProviderId::fromStorage)
    }

    /** Sends what waits for the profile in use. */
    suspend fun retry() {
        val profileId = profiles.activeProfileId.value
        val all = own.change(profileId) { all ->
            all.mapValues { (_, given) ->
                if (given.waiting.isNotEmpty() && (given.tries >= MAX_TRIES || now() - given.at > MAX_AGE_MS)) given.copy(waiting = emptySet()) else given
            }
        }
        all.filterValues { it.waiting.isNotEmpty() }.keys.forEach { send(profileId, it) }
    }

    fun retrySoon() {
        if (retryJob?.isActive == true) return
        retryJob = scope.launch {
            for (waitMs in RETRY_STEPS_MS) {
                delay(waitMs)
                if (own.all.value.orEmpty().values.none { it.waiting.isNotEmpty() }) break
                retry()
            }
        }
    }

    /** Tells every waiting service at once and gives those still waiting. One at a time, so an older rating never lands last. */
    private suspend fun send(profileId: Int, key: String): Set<String> = sending.withLock {
        if (profiles.activeProfileId.value != profileId) return emptySet()
        val given = own.change(profileId) { it }[key] ?: return emptySet()
        val asked = given.waiting.mapNotNull { providersById[TrackingProviderId.fromStorage(it)] }
            .filter { trackingProviders.isAuthenticated(it.providerId) }
        if (asked.isEmpty()) return given.waiting
        val done = coroutineScope {
            asked.map { service -> async { service.providerId.storageId.takeIf { service.takes(profileId, given) } } }.awaitAll().filterNotNull().toSet()
        }
        val after = own.change(profileId) { all ->
            val latest = all[key]
            if (latest == null || latest.at != given.at) all
            else all + (key to latest.copy(waiting = latest.waiting - done, tries = latest.tries + if (done.size < asked.size) 1 else 0))
        }
        after[key]?.waiting.orEmpty()
    }

    private suspend fun TrackingRatingProvider.takes(profileId: Int, given: OwnRating): Boolean = try {
        withTimeout(GIVE_UP_AFTER_MS) { rate(profileId, given.media, given.rating) }.isComplete
    } catch (error: CancellationException) {
        // An account switched meanwhile, or no answer in time, ends that call only.
        currentCoroutineContext().ensureActive()
        false
    } catch (_: Exception) {
        false
    }

    private fun connected(media: TrackingMediaReference): List<TrackingRatingProvider> =
        providersById.values.filter { trackingProviders.isAuthenticated(it.providerId) && it.supports(media) }

    private fun TrackingMediaReference.ratingKey(): String =
        stableKey + episode?.let { ":${it.season ?: -1}:${it.number}" }.orEmpty()

    companion object {
        const val MAX = 10
        internal const val MAX_TRIES = 8
        internal const val MAX_AGE_MS = 14L * 24 * 60 * 60 * 1_000
        internal const val CATCH_UP_MS = 10 * 60_000L
        private const val ANSWER_WITHIN_MS = 5_000L
        private const val GIVE_UP_AFTER_MS = 60_000L
        private val RETRY_STEPS_MS = longArrayOf(60_000L, 5 * 60_000L, 30 * 60_000L)
    }
}
