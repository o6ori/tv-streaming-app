package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.streamrules.AutoPlayRules
import com.nuvio.tv.core.streamrules.Purpose
import com.nuvio.tv.core.streamrules.StreamChoice
import com.nuvio.tv.core.streamrules.StreamRules
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.domain.model.DebridStreamPreferences
import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * The source to go on with after a failed one: the best left by the viewer's own rules, or the next in the list for a
 * viewer who picks from the list, [inListOrder].
 */
internal suspend fun PlayerRuntimeController.bestFailoverSource(inListOrder: Stream): Stream {
    val videoId = currentVideoId ?: contentId ?: return inListOrder
    val state = _uiState.value
    val season = currentSeason
    val episode = currentEpisode
    val settings = playerSettingsDataStore.playerSettings.first()
    if (settings.streamAutoPlayMode == StreamAutoPlayMode.MANUAL) return inListOrder
    return withContext(Dispatchers.Default) {
        nextSourceFallbackCandidate(
            streams = SourceFailoverSelection.live(state.sourceAllStreams, deadSourceStreamUrls, season, episode),
            settings = settings,
            installedAddonNames = streamAddonsFor(videoId).map { it.displayName }.toSet(),
            triedKeys = emptySet(),
            failedAddonName = currentAddonName,
            failedInfoHash = state.currentStreamInfoHash ?: navigationArgs.infoHash,
            runtimeMs = rankingRuntimeMs(),
            debridStreamPreferences = runCatching { debridSettingsDataStore.settings.first().streamPreferences }.getOrNull(),
            rules = streamRulesFor(videoId, season, episode),
            originalLanguage = contentLanguage,
            anime = animeTitle(),
            airingSeason = airingSeason()
        )
    } ?: inListOrder
}

/**
 * The best stream auto source selection would pick from [streams], leaving out the sources
 * already tried and other copies of the torrent that failed.
 */
internal fun nextSourceFallbackCandidate(
    streams: List<Stream>,
    settings: PlayerSettings,
    installedAddonNames: Set<String>,
    triedKeys: Set<String>,
    failedAddonName: String?,
    failedInfoHash: String?,
    runtimeMs: Long?,
    debridStreamPreferences: DebridStreamPreferences? = null,
    rules: StreamRules? = null,
    originalLanguage: String? = null,
    anime: Boolean = false,
    airingSeason: Int? = null
): Stream? {
    val untried = streams.filterNot { stream ->
        stream.sourceFallbackKey() in triedKeys ||
            (failedInfoHash != null && stream.addonName == failedAddonName &&
                stream.getEffectiveInfoHash().equals(failedInfoHash, ignoreCase = true))
    }
    return StreamChoice.choose(
        streams = untried,
        rules = com.nuvio.tv.core.player.AutoPlaySelection.rulesFor(
            AutoPlayRules.from(settings, installedAddonNames), debridStreamPreferences, rules
        ),
        purpose = Purpose.FALLBACK,
        runtimeMs = runtimeMs,
        originalLanguage = originalLanguage,
        anime = anime,
        airingSeason = airingSeason
    )
}

/** Identifies a source across fresh, prepared and resolved copies of the same stream. */
/** A next episode auto play started counts as Arc's pick, like the first one; a hand-picked episode does not. */
internal fun autoSelectedUrlAfterEpisodeSwitch(isAutoPlay: Boolean, playbackUrl: String): String? =
    playbackUrl.takeIf { isAutoPlay && it.isNotBlank() && !it.startsWith("torrent://") }

internal fun Stream.sourceFallbackKey(): String =
    getEffectiveInfoHash()?.lowercase()?.let { hash -> "torrent:$addonName:$hash:${getEffectiveFileIdx() ?: -1}" }
        ?: getStreamUrl()?.let { url -> "url:$url" }
        ?: "meta:$addonName:${name.orEmpty()}:${description.orEmpty()}"
