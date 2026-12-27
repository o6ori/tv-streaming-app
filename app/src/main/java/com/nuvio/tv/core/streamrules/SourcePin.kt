package com.nuvio.tv.core.streamrules

import com.nuvio.tv.core.player.StreamAutoPlaySelector
import com.nuvio.tv.data.local.CachedStreamLink
import com.nuvio.tv.domain.model.Stream

/** The kind of source a viewer chose for one title: for a show it holds for every episode. */
data class SourcePin(val group: String?, val addon: String, val resolution: Int?) {
    /**
     * The first of [streams] that is this source: the same release group, best of all from the same addon in the same
     * quality. A release without a group is known by its addon and quality. Null when it is not there, so the rules pick.
     */
    fun findIn(streams: List<Stream>): Stream? {
        val fits = streams.filter(StreamAutoPlaySelector::isPlayable).mapNotNull { stream ->
            val traits = StreamReader.read(stream)
            val sameAddon = stream.addonName == addon
            val sameQuality = traits.resolution == resolution
            val points = when {
                group == null -> if (traits.group == null && sameAddon && sameQuality) 1 else return@mapNotNull null
                !group.equals(traits.group, ignoreCase = true) -> return@mapNotNull null
                else -> (if (sameQuality) 2 else 0) + (if (sameAddon) 1 else 0)
            }
            stream to points
        }
        return fits.maxByOrNull { it.second }?.first
    }

    /** True when the link saved from the last time came from this source. */
    fun fits(saved: CachedStreamLink): Boolean = findIn(
        listOf(
            Stream(
                name = saved.streamName, title = saved.filename, description = saved.streamDescription,
                url = saved.url.ifBlank { null }, ytId = null, infoHash = saved.infoHash, fileIdx = saved.fileIdx,
                externalUrl = null, behaviorHints = null, addonName = saved.addonName.orEmpty(), addonLogo = null
            )
        )
    ) != null

    companion object {
        fun of(item: RankedStream): SourcePin =
            SourcePin(item.traits.group?.takeIf { it.isNotBlank() }, item.stream.addonName, item.traits.resolution)
    }
}
