package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackerMarkRetryCore
import com.nuvio.tv.core.tracking.TrackingCapability
import com.nuvio.tv.core.tracking.TrackingHistoryItem
import com.nuvio.tv.core.tracking.TrackingHistoryWriter
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.core.tracking.TrackingMutationResult
import com.nuvio.tv.core.tracking.TrackingProvider
import com.nuvio.tv.core.tracking.TrackingProviderDescriptor
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingRatingProvider
import com.nuvio.tv.core.tracking.TrackingScrobbleAction
import com.nuvio.tv.core.tracking.TrackingScrobbleEvent
import com.nuvio.tv.core.tracking.TrackingScrobbler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** What the viewer's list says about a title now. */
internal data class AniListListed(val status: String, val progress: Int, val repeat: Int)
internal data class AniListChange(val progress: Int, val status: String, val repeat: Int? = null)

/**
 * What watching [episode] changes, or null for nothing. Progress never goes down, and a title already completed stays
 * so when it is watched again. [total] is null while it is still airing.
 */
internal fun aniListChange(listed: AniListListed?, episode: Int, total: Int?): AniListChange? {
    if (episode < 1 || total != null && episode > total) return null
    if (listed != null && (listed.status == "COMPLETED" || episode <= listed.progress)) return null
    val rewatching = listed?.status == "REPEATING"
    return when {
        episode == total -> AniListChange(episode, "COMPLETED", if (rewatching) listed.repeat + 1 else null)
        rewatching -> AniListChange(episode, "REPEATING")
        else -> AniListChange(episode, "CURRENT")
    }
}

/** Reads and changes the signed-in viewer's anime list. */
@Singleton
class AniListList @Inject constructor(private val auth: AniListAuth, private val ids: AniListIds) {
    // One at a time: each change is worked out from what the list said just before.
    private val lock = Mutex()

    private class Title(val id: Long, val total: Int?, val listed: AniListListed?)

    /** Nothing happens for a title that is not anime. Throws when AniList could not be asked. */
    suspend fun watched(account: AniListAccount, media: Collection<TrackingMediaReference>): Int = lock.withLock {
        val furthest = linkedMapOf<AniListId, Int>()
        media.forEach { item ->
            val entry = ids.entryOf(item) ?: return@forEach
            val episode = entry.episode ?: return@forEach
            furthest[entry.id] = maxOf(furthest[entry.id] ?: 0, episode)
        }
        furthest.entries.count { (id, episode) ->
            val title = title(account, id) ?: return@count false
            val change = aniListChange(title.listed, episode, title.total) ?: return@count false
            val values = mutableMapOf<String, Any>("mediaId" to title.id, "progress" to change.progress, "status" to change.status)
            change.repeat?.let { values["repeat"] = it }
            auth.ask(account, SAVE, values)
            true
        }
    }

    /** False when the title is not anime, or its season is not known for certain. */
    suspend fun rate(account: AniListAccount, media: TrackingMediaReference, rating: Int?): Boolean = lock.withLock {
        val entry = ids.entryOf(media) ?: return false
        val title = title(account, entry.id) ?: return false
        if (title.listed == null && rating == null) return true
        val values = mutableMapOf<String, Any>("mediaId" to title.id, "score" to (rating ?: 0) * 10)
        // A score alone would add the title without saying why it is there.
        if (title.listed == null) values["status"] = if (title.total == 1) "COMPLETED" else "CURRENT"
        auth.ask(account, SCORE, values)
        true
    }

    private suspend fun title(account: AniListAccount, id: AniListId): Title? {
        val (name, value) = when (id) {
            is AniListId.Own -> "id" to id.value
            is AniListId.Mal -> "idMal" to id.value
        }
        val media = try {
            auth.ask(account, "query(\$id:Int){Media($name:\$id,type:ANIME){id episodes mediaListEntry{status progress repeat}}}", mapOf("id" to value))
                .optJSONObject("Media")
        } catch (error: AniListException) {
            if (error.status != 404) throw error
            null
        } ?: return null
        val listed = media.optJSONObject("mediaListEntry")?.let { AniListListed(it.optString("status"), it.optInt("progress"), it.optInt("repeat")) }
        return Title(media.getLong("id"), media.count("episodes"), listed)
    }

    private fun JSONObject.count(name: String): Int? = optInt(name, 0).takeIf { it > 0 }

    private companion object {
        const val SAVE = "mutation(\$mediaId:Int,\$progress:Int,\$status:MediaListStatus,\$repeat:Int)" +
            "{SaveMediaListEntry(mediaId:\$mediaId,progress:\$progress,status:\$status,repeat:\$repeat){id}}"
        const val SCORE = "mutation(\$mediaId:Int,\$score:Int,\$status:MediaListStatus)" +
            "{SaveMediaListEntry(mediaId:\$mediaId,scoreRaw:\$score,status:\$status){id}}"
    }
}

@Singleton
class AniListTrackingProvider @Inject constructor(
    auth: AniListAuth,
    override val scrobbler: AniListScrobbler
) : TrackingProvider {
    override val descriptor = TrackingProviderDescriptor(
        TrackingProviderId.ANILIST,
        "AniList",
        setOf(TrackingCapability.AUTHENTICATION, TrackingCapability.SCROBBLE, TrackingCapability.WATCHED_WRITE, TrackingCapability.RATINGS)
    )
    override val isAuthenticated: StateFlow<Boolean> = auth.state.map { it.isSignedIn }
        .stateIn(CoroutineScope(SupervisorJob() + Dispatchers.IO), SharingStarted.Eagerly, auth.state.value.isSignedIn)
}

/** AniList has no "watching now", so only the end of an episode or a film is sent. */
@Singleton
class AniListScrobbler @Inject constructor(private val auth: AniListAuth, private val list: AniListList) : TrackingScrobbler {
    override val providerId = TrackingProviderId.ANILIST
    override val stopsWhenLeftPaused = true

    override suspend fun scrobble(action: TrackingScrobbleAction, event: TrackingScrobbleEvent) {
        if (action != TrackingScrobbleAction.STOP || !TrackerMarkRetryCore.endsPlayback(event)) return
        val account = auth.state.value.takeIf { it.isSignedIn } ?: return
        list.watched(account, listOf(event.media))
    }
}

/** Marks set by hand, and those the end of a film could not deliver. */
@Singleton
class AniListHistoryWriter @Inject constructor(private val auth: AniListAuth, private val list: AniListList) : TrackingHistoryWriter {
    override val providerId = TrackingProviderId.ANILIST
    override val isConnected: Flow<Boolean> = auth.state.map { it.isSignedIn }.distinctUntilChanged()

    override suspend fun addToHistory(profileId: Int, items: Collection<TrackingHistoryItem>): TrackingMutationResult {
        val account = auth.state.value.takeIf { it.isSignedIn && it.profileId == profileId } ?: return TrackingMutationResult(0)
        val media = items.filterNot(TrackingHistoryItem::isWholeSeriesMark).map { it.media }
        return TrackingMutationResult(attemptedCount = media.size, addedCount = list.watched(account, media))
    }

    /** AniList keeps how far someone got, not single episodes, and that never goes down from here. */
    override suspend fun removeFromHistory(profileId: Int, items: Collection<TrackingMediaReference>) = TrackingMutationResult(0)
}

@Singleton
class AniListRatings @Inject constructor(private val auth: AniListAuth, private val list: AniListList) : TrackingRatingProvider {
    override val providerId = TrackingProviderId.ANILIST
    override val changes: Flow<Any?> = auth.state

    // AniList has one score for a season and none for an episode.
    override fun supports(media: TrackingMediaReference) = media.episode == null && media.ids.hasAny

    override fun rating(media: TrackingMediaReference): Double? = null

    override suspend fun rate(profileId: Int, media: TrackingMediaReference, rating: Int?): TrackingMutationResult {
        val account = auth.state.value.takeIf { it.isSignedIn && it.profileId == profileId } ?: return TrackingMutationResult(1, 1)
        return if (list.rate(account, media, rating)) TrackingMutationResult(1) else TrackingMutationResult(0)
    }
}
