package com.nuvio.tv.ui.screens.player

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import com.nuvio.tv.R

/** Credits and closing scenes stay well under this share, so whoever sees the film out is never taken for cut off. */
private const val PLAYED_OUT_SHARE = 0.85

/**
 * Whether playback stopped at [positionMs] although the file says it runs for [durationMs]: the source cut the film off.
 * Only the file's own length is trusted. The length listed for a title is often the show's usual one, or wrong.
 */
internal fun endedEarly(positionMs: Long, durationMs: Long): Boolean =
    durationMs > 0L && !isShortPlaceholderDuration(durationMs) && positionMs in 0L until (durationMs * PLAYED_OUT_SHARE).toLong()

/**
 * A file cut short on the server still names its full length, so ExoPlayer lets the clock run on over a black screen
 * until that length is reached. This notices it at once: the sound has ended and no new picture has come for a while.
 */
internal class RanDry {
    private var sinceMs = -1L
    private var frames = -1
    private var told = false

    /** True once for each time the stream runs dry. */
    fun tick(nowMs: Long, soundEnded: Boolean, framesShown: Int): Boolean {
        if (!soundEnded) {
            sinceMs = -1L
            told = false
            return false
        }
        if (sinceMs < 0L || framesShown != frames) {
            frames = framesShown
            sinceMs = nowMs
            return false
        }
        if (told || nowMs - sinceMs < RAN_DRY_MS) return false
        told = true
        return true
    }

    companion object {
        const val RAN_DRY_MS = 3_000L
    }
}

internal fun PlayerRuntimeController.checkExoRanDry(player: ExoPlayer) {
    if (!player.isPlaying) return
    val soundEnded = endDetectionArmed && hasRenderedFirstFrame && allSoundEnded(player)
    val framesShown = player.videoDecoderCounters?.also { it.ensureUpdated() }?.renderedOutputBufferCount ?: 0
    if (!ranDry.tick(SystemClock.elapsedRealtime(), soundEnded, framesShown)) return
    if (!_uiState.value.error.isNullOrBlank() || isPlayingDiscExtra() || isPlaceholderPlayback() || !endedEarlyNow()) return
    goOnAfterEarlyEnd()
    player.pause()
}

/** Without a sound track the picture has to have ended. */
private fun allSoundEnded(player: ExoPlayer): Boolean = runCatching {
    fun running(type: Int) = (0 until player.rendererCount)
        .filter { player.getRendererType(it) == type }
        .map(player::getRenderer)
        .filter { it.state != Renderer.STATE_DISABLED }
    val tracks = running(C.TRACK_TYPE_AUDIO).ifEmpty { running(C.TRACK_TYPE_VIDEO) }
    tracks.isNotEmpty() && tracks.all { it.isEnded }
}.getOrDefault(false)

internal fun PlayerRuntimeController.endedEarlyNow(): Boolean {
    if (com.nuvio.tv.core.formatcheck.FormatCheckSession.active || _playbackTimeline.value.isLive) return false
    val position = currentPlaybackPositionMs() ?: return false
    return endedEarly(position, maxOf(currentPlaybackDurationMs(), lastKnownDuration))
}

/** The film goes on from another source at the same place; it is not watched, and the next episode does not start. */
internal fun PlayerRuntimeController.goOnAfterEarlyEnd() {
    Log.w(
        PlayerRuntimeController.TAG,
        "ENDED_EARLY positionMs=${currentPlaybackPositionMs()} durationMs=$lastKnownDuration host=${currentStreamUrl.safeHost()}"
    )
    cancelNextEpisodeAutoPlayOnFatalError()
    saveWatchProgressIfNeeded()
    val message = context.getString(R.string.player_error_ended_early)
    if (!advanceToNextLiveSource(message)) surfaceSourceFailoverError(message)
}
