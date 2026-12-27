package com.nuvio.tv.ui.screens.sports

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.nuvio.tv.core.sports.LiveLink
import com.nuvio.tv.ui.screens.player.LiveStallWatch
import com.nuvio.tv.ui.screens.player.PlayerPlaybackNetworking
import com.nuvio.tv.ui.screens.player.SilentTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun troubleOf(errorCode: Int): GameTrouble? = when (errorCode) {
    // It fell too far behind the live moment, which is no fault of the link.
    PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> null
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED -> GameTrouble.DECODER
    else -> GameTrouble.LINK
}

/** A list of pictures by its ending, for links that do not say so themselves. */
internal fun liveMimeType(url: String): String? = url.substringBefore('?').substringBefore('#').lowercase().let {
    when {
        it.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
        it.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
        else -> null
    }
}

/**
 * Plays one of two games, with a small buffer: two full ones would not fit in a stick's memory. Four seconds are always
 * loaded, whatever their size, because a limit in bytes alone stops a sharp picture for good once a single piece fills it.
 */
@OptIn(UnstableApi::class)
internal class LiveGamePlayer(private val context: Context, scope: CoroutineScope, private val trouble: (GameTrouble) -> Unit) : GamePlayback {
    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setLoadControl(
            DefaultLoadControl.Builder().setBufferDurationsMs(LEAST_LOADED_MS, 15_000, 1_500, 3_000).setTargetBufferBytes(12 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(true).build()
        ).build()
    private var url = ""
    private val stall = LiveStallWatch()
    private val watch: Job

    init {
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val what = troubleOf(error.errorCode)
                Log.w(TAG, "a game stopped: ${error.errorCodeName}")
                // After the player has told everyone, because what follows may let it go.
                scope.launch {
                    if (what != null) return@launch trouble(what)
                    player.seekToDefaultPosition()
                    player.prepare()
                }
            }
        })
        player.playWhenReady = true
        watch = scope.launch {
            while (true) {
                delay(1_000)
                if (stall.tick(SystemClock.elapsedRealtime(), url, player.currentPosition, player.playerError == null, hasAnotherLink = false) == LiveStallWatch.Verdict.STALLED) {
                    trouble(GameTrouble.LINK)
                }
            }
        }
    }

    override fun open(link: LiveLink) {
        url = link.url
        val headers = PlayerPlaybackNetworking.resolvePlaybackHeadersForUrl(link.url, link.headers)
        val item = MediaItem.Builder().setUri(link.url).setMimeType(liveMimeType(link.url)).build()
        player.setMediaSource(DefaultMediaSourceFactory(PlayerPlaybackNetworking.createDataSourceFactory(context, headers)).createMediaSource(item))
        player.prepare()
    }

    override fun limit(maxHeight: Int?) {
        val next = player.trackSelectionParameters.buildUpon().setMaxVideoSize(Int.MAX_VALUE, maxHeight ?: Int.MAX_VALUE).build()
        if (next != player.trackSelectionParameters) player.trackSelectionParameters = next
    }

    /** The silent game's sound is not decoded at all: a receiver that decodes it itself does not listen to the volume. */
    override fun hear(on: Boolean) {
        val next = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !on || SilentTest.on).build()
        if (next != player.trackSelectionParameters) player.trackSelectionParameters = next
        player.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), on && !SilentTest.on
        )
    }

    override fun pictures(): Pictures = player.videoDecoderCounters.let { Pictures(it?.renderedOutputBufferCount ?: 0, it?.droppedBufferCount ?: 0) }

    override fun release() {
        watch.cancel()
        player.release()
    }

    private companion object {
        const val TAG = "TwoGames"
        const val LEAST_LOADED_MS = 4_000
    }
}
