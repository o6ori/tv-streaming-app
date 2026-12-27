package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.streamrules.DeviceFacts
import com.nuvio.tv.core.streamrules.StreamRules
import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamListSort
import com.nuvio.tv.domain.model.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceFallbackTest {
    private val settings = PlayerSettings(
        streamAutoPlayFallbackOnFailure = true,
        streamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM
    )
    private val candidates = (1..5).map { index -> stream(name = "Source $index", url = "https://example.com/source-$index.mkv") }

    private fun stream(
        name: String = "4K",
        url: String? = null,
        infoHash: String? = null,
        debridResolved: Boolean = false
    ) = Stream(
        name = name,
        title = null,
        description = null,
        url = url,
        ytId = null,
        infoHash = infoHash,
        fileIdx = null,
        externalUrl = null,
        behaviorHints = null,
        addonName = "Test",
        addonLogo = null,
        debridResolved = debridResolved
    )

    @Test
    fun resolvedDebridCopyHasTheSameKeyAsTheTorrent() {
        val torrent = stream(infoHash = "ABC")
        val resolved = stream(url = "https://cdn.example.com/dld/file?token=1", infoHash = "abc", debridResolved = true)

        assertEquals(torrent.sourceFallbackKey(), resolved.sourceFallbackKey())
    }

    @Test
    fun differentLinksHaveDifferentKeys() {
        assertNotEquals(
            stream(url = "https://example.com/a.mkv").sourceFallbackKey(),
            stream(url = "https://example.com/b.mkv").sourceFallbackKey()
        )
    }

    @Test
    fun fallbackAppliesOnlyWithAutoSelectionAndTheInternalPlayer() {
        val enabled = PlayerSettings(streamAutoPlayFallbackOnFailure = true, streamAutoPlayMode = StreamAutoPlayMode.FIRST_STREAM)

        assertTrue(enabled.streamAutoPlayFallbackActive)
        assertFalse(enabled.copy(streamAutoPlayMode = StreamAutoPlayMode.MANUAL).streamAutoPlayFallbackActive)
        assertFalse(enabled.copy(playerPreference = PlayerPreference.EXTERNAL).streamAutoPlayFallbackActive)
        assertFalse(enabled.copy(streamAutoPlayFallbackOnFailure = false).streamAutoPlayFallbackActive)
    }

    @Test
    fun nextCandidateIsTheFirstMatchNotTriedYet() {
        val next = next(candidates, triedKeys = setOf(candidates[0].sourceFallbackKey()))

        assertEquals(candidates[1], next)
    }

    @Test
    fun otherCopiesOfTheFailedTorrentAreSkipped() {
        val sameTorrent = stream(name = "Same", url = "https://example.com/same.mkv", infoHash = HASH)

        assertEquals(candidates[0], next(listOf(sameTorrent, candidates[0]), failedInfoHash = HASH))
    }

    @Test
    fun noCandidateWhenEverySourceWasTried() {
        assertNull(next(candidates, triedKeys = candidates.map { it.sourceFallbackKey() }.toSet()))
    }

    @Test
    fun regexModeOnlyFallsBackToMatchingSources() {
        val regexSettings = settings.copy(streamAutoPlayMode = StreamAutoPlayMode.REGEX_MATCH, streamAutoPlayRegex = "Source 3")

        assertEquals(candidates[2], next(candidates, settings = regexSettings))
    }

    @Test
    fun firstStreamFallbackFollowsTheListSort() {
        val low = stream(name = "Movie 720p", url = "https://example.com/low.mkv")
        val high = stream(name = "Movie 2160p", url = "https://example.com/high.mkv")
        val streams = listOf(low, high)
        val ranked = settings.copy(streamListSort = StreamListSort.BEST_QUALITY_FIRST)

        assertEquals(low, next(streams, settings = settings.copy(streamListSort = StreamListSort.SOURCE_ORDER)))
        assertEquals(high, next(streams, settings = ranked))
        assertEquals(high, next(streams, settings = settings.copy(streamListSort = StreamListSort.RESOLUTION_THEN_SIZE)))
        assertEquals(low, next(streams, settings = ranked, triedKeys = setOf(high.sourceFallbackKey())))
    }

    private fun next(
        streams: List<Stream>,
        settings: PlayerSettings = this.settings,
        triedKeys: Set<String> = emptySet(),
        failedInfoHash: String? = null
    ) = nextSourceFallbackCandidate(
        streams = streams,
        settings = settings,
        installedAddonNames = setOf("Test"),
        triedKeys = triedKeys,
        failedAddonName = "Test",
        failedInfoHash = failedInfoHash,
        runtimeMs = null
    )

    private companion object {
        const val HASH = "0123456789abcdef0123456789abcdef01234567"
    }

    /** Seen on a stick without Dolby Vision: the copy after a dead one was Dolby Vision only, and came out green. */
    @Test
    fun aTvWithoutDolbyVisionGoesPastACopyItCannotShow() {
        val wrong = stream(name = "Film 2026 1080p NF WEB-DL DDP5 1 Atmos DV H 265-A", url = "https://example.com/dv.mkv")
        val right = stream(name = "Film 2026 1080p WEB-DL DDP5 1 H 264-B", url = "https://example.com/avc.mkv")
        val noDolbyVision = DeviceFacts(hdr = emptySet(), dolbyVisionPlaysAsHdr10 = false, checkedAtMs = 1L)
        val best = nextSourceFallbackCandidate(
            streams = listOf(wrong, right),
            settings = PlayerSettings(streamAutoPlayFallbackOnFailure = true, streamAutoPlayMode = StreamAutoPlayMode.QUALITY_RANK),
            installedAddonNames = setOf("Test"), triedKeys = emptySet(), failedAddonName = null, failedInfoHash = null,
            runtimeMs = null, rules = StreamRules(device = noDolbyVision)
        )
        assertEquals(right, best)
    }
}
