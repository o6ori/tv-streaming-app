package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.player.thumbnail.CopyChoice
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.StreamDebridCacheState

/**
 * Which list entry the player may switch to on its own when a source fails.
 *
 * Entries with a playable http(s) link qualify, media server entries (their link is made when they
 * are opened), and debrid entries the service reports as cached: those are added only if cached, so
 * no download starts. Plain torrents and magnets are skipped (they would play peer to peer), as are
 * uncached entries, external links (they open a browser) and Usenet entries (they fetch the release).
 */
internal object SourceFailoverSelection {

    /**
     * The server version, the link, or for a debrid entry not prepared yet its torrent and file,
     * so a failed entry is not tried twice.
     */
    fun failoverKey(stream: Stream): String? =
        stream.serverTarget?.key()
            ?: stream.getStreamUrl()?.takeIf { it.isNotBlank() }
            ?: stream.getEffectiveInfoHash()?.let { "$it:${stream.getEffectiveFileIdx() ?: -1}" }

    fun isAutoFailoverPlayable(stream: Stream, season: Int?, episode: Int?): Boolean {
        if (stream.isExternal()) return false
        if (isUsenet(stream)) return false
        if (stream.serverTarget != null) return true
        when (stream.debridCacheStatus?.state) {
            null, StreamDebridCacheState.CACHED -> Unit
            StreamDebridCacheState.CHECKING,
            StreamDebridCacheState.NOT_CACHED,
            StreamDebridCacheState.UNKNOWN -> return false
        }
        if (!stream.isDirectDebrid()) {
            if (stream.isTorrent()) return false
            val url = stream.getStreamUrl()?.trim() ?: return false
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                return false
            }
        }
        val resolve = stream.clientResolve
        if (resolve != null) {
            if (season != null && resolve.season != null && resolve.season != season) return false
            if (episode != null && resolve.episode != null && resolve.episode != episode) return false
        }
        return true
    }

    /** A Usenet entry, by its add-on's marking, its link or its name (an NZB indexer or "Usenet"). */
    fun isUsenet(stream: Stream): Boolean {
        if (stream.isUsenet()) return true
        stream.clientResolve?.let { if (CopyChoice.usenetMarked(it.type, it.service)) return true }
        if (SlowStartServer.isUsenet(stream.getStreamUrl())) return true
        return SlowStartServer.USENET_NAME.containsMatchIn(stream.name?.lineSequence()?.firstOrNull().orEmpty())
    }

    /**
     * The first playable entry after [currentIndex], going round to the top of the list: the entry that played may
     * have been picked from the middle. Null when the list belongs to another request.
     */
    fun selectNext(
        streams: List<Stream>,
        currentIndex: Int,
        listRequestKey: String?,
        currentRequestKey: String?,
        deadUrls: Set<String>,
        season: Int?,
        episode: Int?
    ): Stream? {
        if (currentRequestKey == null || listRequestKey != currentRequestKey) return null
        val after = if (currentIndex >= 0) streams.drop(currentIndex + 1) + streams.take(currentIndex) else streams
        return live(after, deadUrls, season, episode).firstOrNull()
    }

    /** The entries the player may still switch to on its own, in the order given. */
    fun live(streams: List<Stream>, deadUrls: Set<String>, season: Int?, episode: Int?): List<Stream> =
        streams.filter { isAutoFailoverPlayable(it, season, episode) && failoverKey(it)?.let { key -> key !in deadUrls } == true }

    /**
     * Whether a source that failed after it had played hands over to the next: only for a link that stopped answering,
     * never for a picture or sound this box cannot decode, which the next source may well share.
     */
    fun handsOverMidFilm(errorCode: Int, online: Boolean): Boolean = online && errorCode in 2000..2999

    /**
     * Where the next source opens after an automatic switch: the failed source's position, so it does
     * not load from the start first and then seek. Null for a pick by the user or nothing to carry.
     */
    fun startPositionMs(automatic: Boolean, carriedPositionMs: Long?): Long? =
        carriedPositionMs?.takeIf { automatic && it > 0L }
}
