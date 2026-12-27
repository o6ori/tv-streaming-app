package com.nuvio.tv.data.anilist

import com.nuvio.tv.core.tracking.TrackerApps
import com.nuvio.tv.core.tracking.TrackingMediaKind
import com.nuvio.tv.core.tracking.TrackingMediaReference
import com.nuvio.tv.data.repository.SimklIdResolver
import com.nuvio.tv.data.repository.findEpisodeEntry
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** AniList lists each season as a title of its own; [episode] counts from that season's start, and is 1 for a film. */
data class AniListEntry(val id: AniListId, val episode: Int?)

sealed interface AniListId {
    data class Own(val value: Long) : AniListId
    data class Mal(val value: Long) : AniListId
}

/**
 * Finds a title on AniList. Anime catalogues name the entry themselves. For other ids the link comes from Simkl, which
 * needs the app's Simkl id but no account; without that id such titles are left alone rather than guessed by name.
 */
@Singleton
class AniListIds internal constructor(private val hasSimkl: () -> Boolean, private val simkl: SimklIdResolver) {
    @Inject
    constructor(apps: TrackerApps, simkl: SimklIdResolver) : this({ apps.simklId().isNotEmpty() }, simkl)

    /** Null when the title is not anime or cannot be placed for certain. Throws when that could not be found out. */
    suspend fun entryOf(media: TrackingMediaReference): AniListEntry? {
        val ids = media.ids
        val film = media.kind == TrackingMediaKind.MOVIE || media.catalog?.contentType.equals("movie", ignoreCase = true)
        val number = if (film) 1 else media.episode?.number
        ids.anilist?.let { return AniListEntry(AniListId.Own(it), number) }
        ids.mal?.let { return AniListEntry(AniListId.Mal(it), number) }
        if (!hasSimkl()) return null
        val entryId = ids.kitsu?.let { "kitsu" to "$it" } ?: ids.anidb?.let { "anidb" to "$it" }
        val (source, id) = entryId
            ?: ids.imdb?.takeIf(String::isNotBlank)?.let { "imdb" to it }
            ?: ids.tmdb?.let { "tmdb" to "$it" }
            ?: ids.tvdb?.takeIf(String::isNotBlank)?.let { "tvdb" to it }
            ?: return null
        val base = simkl.resolveIds(source, id, (if (film) "movie" else "series").takeIf { source == "tmdb" })
            ?: throw IOException("No answer about the title")
        if (base.type != "anime") return null
        val own = base.anilist?.toLongOrNull()?.let(AniListId::Own)
        if (entryId != null || film || base.animeType == "movie") return own?.let { AniListEntry(it, if (base.animeType == "movie") 1 else number) }
        val season = media.episode?.season
        if (season == null || number == null) return own?.takeIf { base.sameShow.isEmpty() }?.let { AniListEntry(it, null) }
        if (season < 1) return null
        var place: AniListEntry? = null
        val search = simkl.findEpisodeEntry(base, season, number) { entry, mapping ->
            val at = mapping.firstOrNull { it.tvdbSeason == season && it.tvdbEpisode == number }
            if (at != null) place = entry.anilist?.toLongOrNull()?.let { AniListEntry(AniListId.Own(it), at.animeEpisode) }
        }
        if (search.entry != null) return place
        // Without episode numbers to go by, only a first season with no others is certain to be this entry.
        return own?.takeIf { !search.anyMapped && season == 1 && base.sameShow.isEmpty() }?.let { AniListEntry(it, number) }
    }
}
