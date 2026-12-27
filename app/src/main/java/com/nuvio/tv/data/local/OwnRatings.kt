package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackingCatalogReference
import com.nuvio.tv.core.tracking.TrackingEpisode
import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.core.tracking.TrackingMediaKind
import com.nuvio.tv.core.tracking.TrackingMediaReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** A rating given on this TV; [rating] is null once it was taken back. [waiting] are the services still to be told. */
data class OwnRating(
    val media: TrackingMediaReference,
    val rating: Int?,
    val at: Long,
    val waiting: Set<String> = emptySet(),
    val tries: Int = 0
)

interface OwnRatingsStore {
    /** The profile's ratings by title or episode; null until they have been read. */
    val all: StateFlow<Map<String, OwnRating>?>

    /** Changes them in one step and gives what they are afterwards. */
    suspend fun change(profileId: Int, edit: (Map<String, OwnRating>) -> Map<String, OwnRating>): Map<String, OwnRating>
}

@Singleton
class OwnRatings @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    profileManager: ProfileManager
) : OwnRatingsStore {
    @OptIn(ExperimentalCoroutinesApi::class)
    override val all: StateFlow<Map<String, OwnRating>?> = profileManager.activeProfileId
        .flatMapLatest { profileId ->
            factory.get(profileId, FEATURE).data
                .map<_, Map<String, OwnRating>?> { prefs -> decode(prefs[KEY]) }
                .onStart { emit(null) }
        }
        .stateIn(CoroutineScope(SupervisorJob() + Dispatchers.Default), SharingStarted.Eagerly, null)

    override suspend fun change(profileId: Int, edit: (Map<String, OwnRating>) -> Map<String, OwnRating>): Map<String, OwnRating> {
        var after = emptyMap<String, OwnRating>()
        factory.get(profileId, FEATURE).edit { prefs ->
            after = edit(decode(prefs[KEY]))
            prefs[KEY] = encode(after)
        }
        return after
    }

    companion object {
        private const val FEATURE = "own_ratings"
        private val KEY = stringPreferencesKey("ratings")

        internal fun encode(ratings: Map<String, OwnRating>): String = JSONArray(
            ratings.map { (key, own) ->
                JSONObject().put("key", key).put("media", own.media.json()).put("rating", own.rating).put("at", own.at)
                    .put("waiting", JSONArray(own.waiting.toList())).put("tries", own.tries)
            }
        ).toString()

        internal fun decode(text: String?): Map<String, OwnRating> {
            val list = runCatching { JSONArray(text.orEmpty()) }.getOrNull() ?: return emptyMap()
            return (0 until list.length()).mapNotNull { index ->
                runCatching {
                    val json = list.getJSONObject(index)
                    val waiting = json.getJSONArray("waiting")
                    json.getString("key") to OwnRating(
                        media = json.getJSONObject("media").media(),
                        rating = json.number("rating")?.toInt(),
                        at = json.getLong("at"),
                        waiting = (0 until waiting.length()).mapTo(LinkedHashSet()) { waiting.getString(it) },
                        tries = json.optInt("tries")
                    )
                }.getOrNull()
            }.toMap()
        }

        private fun JSONObject.number(name: String): Long? = if (has(name) && !isNull(name)) getLong(name) else null
        private fun JSONObject.text(name: String): String? = if (has(name) && !isNull(name)) getString(name) else null

        private fun TrackingMediaReference.json() = JSONObject()
            .put("kind", kind.name).put("title", title).put("year", year)
            .put("imdb", ids.imdb).put("tmdb", ids.tmdb).put("tvdb", ids.tvdb).put("trakt", ids.trakt).put("simkl", ids.simkl)
            .put("mal", ids.mal).put("anidb", ids.anidb).put("anilist", ids.anilist).put("kitsu", ids.kitsu).put("mdblist", ids.mdblist)
            .put("episode", episode?.let {
                JSONObject().put("season", it.season).put("number", it.number).put("title", it.title)
                    .put("tvdb", it.tvdbId).put("tmdb", it.tmdbId).put("mapped", it.usesTvdbSeasonMapping)
            })
            .put("catalog", catalog?.let { JSONObject().put("id", it.contentId).put("type", it.contentType).put("video", it.videoId) })

        private fun JSONObject.media() = TrackingMediaReference(
            kind = TrackingMediaKind.valueOf(getString("kind")),
            title = text("title"),
            year = number("year")?.toInt(),
            ids = TrackingExternalIds(
                imdb = text("imdb"), tmdb = number("tmdb"), tvdb = text("tvdb"), trakt = number("trakt"), simkl = number("simkl"),
                mal = number("mal"), anidb = number("anidb"), anilist = number("anilist"), kitsu = number("kitsu"), mdblist = text("mdblist")
            ),
            episode = optJSONObject("episode")?.let {
                TrackingEpisode(
                    it.number("season")?.toInt(), it.getInt("number"), it.text("title"), it.number("tvdb"),
                    it.optBoolean("mapped"), it.number("tmdb")
                )
            },
            catalog = optJSONObject("catalog")?.let { TrackingCatalogReference(it.getString("id"), it.getString("type"), it.text("video")) }
        )
    }
}
