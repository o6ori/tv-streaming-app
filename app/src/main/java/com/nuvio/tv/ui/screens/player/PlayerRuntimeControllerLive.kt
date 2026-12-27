package com.nuvio.tv.ui.screens.player

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.nuvio.tv.R
import com.nuvio.tv.core.sports.LiveRequest
import com.nuvio.tv.core.sports.LiveRequests
import com.nuvio.tv.domain.model.Stream
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Tells when a live stream has stood still for too long. A stream without another link to go to gets more time. */
internal class LiveStallWatch(private val limitMs: Long = LIMIT_MS, private val lastLinkLimitMs: Long = LAST_LINK_LIMIT_MS) {
    enum class Verdict { FINE, HEALTHY, STALLED }

    private var url: String? = null
    private var positionMs: Long? = null
    private var movedAtMs = 0L
    private var goodSinceMs = 0L

    fun tick(nowMs: Long, url: String, positionMs: Long?, shouldMove: Boolean, hasAnotherLink: Boolean): Verdict {
        if (url != this.url) {
            this.url = url
            goodSinceMs = nowMs
            movedAtMs = nowMs
            this.positionMs = positionMs
            return Verdict.FINE
        }
        if (!shouldMove || positionMs != this.positionMs) {
            this.positionMs = positionMs
            movedAtMs = nowMs
            return if (shouldMove && nowMs - goodSinceMs >= HEALTHY_MS) Verdict.HEALTHY else Verdict.FINE
        }
        val stoodMs = nowMs - movedAtMs
        if (stoodMs >= SHORT_STOP_MS) goodSinceMs = nowMs
        if (stoodMs < if (hasAnotherLink) limitMs else lastLinkLimitMs) return Verdict.FINE
        movedAtMs = nowMs
        return Verdict.STALLED
    }

    private companion object {
        const val LIMIT_MS = 12_000L
        const val LAST_LINK_LIMIT_MS = 30_000L
        const val SHORT_STOP_MS = 3_000L
        const val HEALTHY_MS = 120_000L
    }
}

internal val PlayerRuntimeController.isSports: Boolean get() = contentType == LiveRequests.TYPE

internal fun PlayerRuntimeController.liveRequest(): LiveRequest? =
    if (isSports) LiveRequests.startingWith(navigationArgs.streamUrl) else null

/** The first link of [request] that has not failed yet. */
internal fun nextLiveLink(request: LiveRequest?, currentUrl: String, failed: Set<String>): Stream? =
    request?.streams()?.firstOrNull { it.url != currentUrl && it.url !in failed }

internal fun PlayerRuntimeController.watchLiveStream() {
    if (!isSports) return
    val watch = LiveStallWatch()
    scope.launch {
        while (isActive) {
            delay(1_000L)
            val shouldMove = !userPausedManually && !isInBackground && _uiState.value.error == null && !movingToAnotherSource()
            val another = nextLiveLink(liveRequest(), currentStreamUrl, deadSourceStreamUrls) != null
            when (watch.tick(SystemClock.elapsedRealtime(), currentStreamUrl, currentPlaybackPositionMs(), shouldMove, another)) {
                LiveStallWatch.Verdict.FINE -> Unit
                // It has played well for a while, so a link that failed before may be tried again next time.
                LiveStallWatch.Verdict.HEALTHY -> if (deadSourceStreamUrls.isNotEmpty()) {
                    deadSourceStreamUrls.clear()
                    _uiState.update { it.copy(deadSourceStreamUrls = emptySet()) }
                }
                LiveStallWatch.Verdict.STALLED -> if (isOnline()) {
                    Log.w(PlayerRuntimeController.TAG, "LIVE: the stream stood still, another link: $another")
                    advanceToNextLiveLink()
                }
            }
        }
    }
}

/** Goes on with the next link of what was opened, or says in plain words that there is none left. Always takes over. */
internal fun PlayerRuntimeController.advanceToNextLiveLink() {
    if (movingToAnotherSource()) return
    deadSourceStreamUrls.add(currentStreamUrl)
    val next = nextLiveLink(liveRequest(), currentStreamUrl, deadSourceStreamUrls)
    _uiState.update { it.copy(deadSourceStreamUrls = deadSourceStreamUrls.toSet()) }
    if (next == null) {
        heldFailoverCard = null
        releasePlayer(flushPlaybackState = false)
        surfaceSourceFailoverError(context.getString(R.string.player_live_no_link))
        return
    }
    errorRetryJob?.cancel()
    errorRetryJob = scope.launch {
        _uiState.update {
            it.copy(
                error = null, showPauseOverlay = false, showLoadingOverlay = it.loadingOverlayEnabled,
                loadingMessage = context.getString(R.string.player_live_next_link)
            )
        }
        switchToSourceStream(next, automatic = true)
    }
}

/** Where the stream would start if it were opened now, or null for one that is not live or does not say. */
internal fun Player.livePointMs(): Long? {
    val timeline: Timeline = currentTimeline
    if (timeline.isEmpty || !isCurrentMediaItemLive) return null
    return timeline.getWindow(currentMediaItemIndex, Timeline.Window()).defaultPositionMs.takeIf { it != C.TIME_UNSET && it > 0L }
}

internal fun PlayerRuntimeController.backToLive() {
    if (!_playbackTimeline.value.behindLive) return
    val player = _exoPlayer ?: return
    userPausedManually = false
    player.seekToDefaultPosition()
    player.play()
    updatePlaybackTimeline(behindLive = false)
}
