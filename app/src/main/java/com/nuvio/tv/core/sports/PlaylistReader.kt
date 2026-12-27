package com.nuvio.tv.core.sports

import com.nuvio.tv.core.link.linkUri

data class SportsChannel(
    val name: String,
    val group: String?,
    val logo: String?,
    val url: String,
    /** What the list says a player has to send along. */
    val headers: Map<String, String> = emptyMap()
)

enum class PlaylistProblem { EMPTY, NOT_A_LIST, NO_CHANNELS }

sealed interface PlaylistResult {
    /** [more] says that the list went on after the last one kept. */
    data class Channels(val channels: List<SportsChannel>, val more: Boolean) : PlaylistResult

    /** The same kind of file, but it holds the pieces of a single stream: the address itself is what plays. */
    data object OneStream : PlaylistResult

    data class Unreadable(val problem: PlaylistProblem) : PlaylistResult
}

const val PLAYLIST_LIMIT = 5_000

private const val HEADER = "#EXTM3U"
private const val ENTRY = "#EXTINF:"
private const val GROUP = "#EXTGRP:"
private const val OPTION = "#EXTVLCOPT:"
private val STREAM_MARKS = listOf("#EXT-X-TARGETDURATION", "#EXT-X-STREAM-INF", "#EXT-X-MEDIA-SEQUENCE")
private val DETAIL = Regex("""([A-Za-z0-9\-]+)="([^"]*)"""")

/** Reads an M3U list line by line, so a huge one never sits in memory; [from] is where it was read, for short addresses. */
fun readPlaylist(lines: Sequence<String>, from: String, limit: Int = PLAYLIST_LIMIT): PlaylistResult {
    val channels = ArrayList<SportsChannel>()
    val base = linkUri(from)
    var started = false
    var entry: String? = null
    var group: String? = null
    val headers = LinkedHashMap<String, String>()

    for (raw in lines) {
        val line = raw.trim('\uFEFF', ' ', '\t', '\r')
        when {
            line.isEmpty() -> Unit
            !started -> if (line.startsWith(HEADER, ignoreCase = true)) started = true
            else return PlaylistResult.Unreadable(PlaylistProblem.NOT_A_LIST)
            STREAM_MARKS.any(line::startsWith) -> return PlaylistResult.OneStream
            line.startsWith(ENTRY, ignoreCase = true) -> entry = line.substring(ENTRY.length)
            line.startsWith(GROUP, ignoreCase = true) -> group = line.substring(GROUP.length).trim()
            line.startsWith(OPTION, ignoreCase = true) -> headerOf(line.substring(OPTION.length))?.let { headers += it }
            line.startsWith("#") -> Unit
            else -> {
                val url = runCatching { base?.resolve(linkUri(line)) }.getOrNull()
                if (url != null && url.host != null && (url.scheme == "http" || url.scheme == "https")) {
                    if (channels.size == limit) return PlaylistResult.Channels(channels, more = true)
                    val address = if ("://" in line) line else url.toString()
                    channels += channel(entry.orEmpty(), group, address, headers.toMap(), number = channels.size + 1)
                }
                entry = null
                group = null
                headers.clear()
            }
        }
    }
    return when {
        !started -> PlaylistResult.Unreadable(PlaylistProblem.EMPTY)
        channels.isEmpty() -> PlaylistResult.Unreadable(PlaylistProblem.NO_CHANNELS)
        else -> PlaylistResult.Channels(channels, more = false)
    }
}

private fun channel(entry: String, group: String?, url: String, headers: Map<String, String>, number: Int): SportsChannel {
    val details = DETAIL.findAll(entry).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim() }
    fun detail(name: String) = details[name]?.takeIf { it.isNotEmpty() }
    return SportsChannel(
        name = nameIn(entry).ifEmpty { detail("tvg-name") ?: number.toString() },
        group = detail("group-title") ?: group?.takeIf { it.isNotEmpty() },
        logo = detail("tvg-logo")?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
        url = url,
        headers = headers
    )
}

/** What follows the first comma that is not inside quotes. */
private fun nameIn(entry: String): String {
    var quoted = false
    entry.forEachIndexed { at, letter ->
        if (letter == '"') quoted = !quoted
        else if (letter == ',' && !quoted) return entry.substring(at + 1).trim()
    }
    return ""
}

private fun headerOf(option: String): Pair<String, String>? {
    val value = option.substringAfter('=', "").trim().ifEmpty { return null }
    return when (option.substringBefore('=').trim().lowercase()) {
        "http-user-agent" -> "User-Agent" to value
        "http-referrer", "http-referer" -> "Referer" to value
        else -> null
    }
}
