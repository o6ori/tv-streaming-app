package com.nuvio.tv.ui.screens.sports

import android.app.ActivityManager
import android.content.Context
import android.media.MediaFormat
import android.util.Log
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.tv.core.sports.MultiviewReading
import com.nuvio.tv.core.sports.hardwareDecoders
import com.nuvio.tv.core.sports.multiviewSupport
import com.nuvio.tv.ui.screens.player.SilentTest
import kotlinx.coroutines.delay

/**
 * Plays an openly licensed film twice at once and writes to the log how the box copes. Never shown in the app; only
 * `adb shell setprop debug.arc.twogames 720` (both 720p) or `1080` (1080p and 480p) before the start opens it.
 */
internal object TwoVideosTest {
    const val ROUTE = "two_videos_test"

    /** The greatest height of either picture, or null when the test was not asked for. */
    fun heights(asked: String?): Pair<Int, Int>? = when (asked?.trim()) {
        "720" -> 720 to 720
        "1080" -> 1080 to 480
        else -> null
    }

    /** `debug.arc.twogames page`: the real page, with two public test streams. */
    fun wantsPage(asked: String?): Boolean = asked?.trim() == "page"

    fun pageAsked(): Boolean = wantsPage(property())

    fun asked(): Pair<Int, Int>? = heights(property())

    private fun property(): String? = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.arc.twogames") as? String
    }.getOrNull()
}

private const val TAG = "TwoVideos"
private const val LOOK_EVERY_MS = 10_000L

private class Watched(val player: ExoPlayer) {
    var error: String? = null
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun watched(context: Context, height: Int, sound: Boolean, film: String): Watched {
    val load = DefaultLoadControl.Builder().setBufferDurationsMs(10_000, 15_000, 1_500, 3_000).setTargetBufferBytes(12 * 1024 * 1024)
        .setPrioritizeTimeOverSizeThresholds(false).build()
    val player = ExoPlayer.Builder(context).setLoadControl(load).build()
    val watched = Watched(player)
    player.addListener(object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            watched.error = error.errorCodeName
            Log.w(TAG, "refused at ${height}p: ${error.errorCodeName}")
        }
    })
    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
        .setMaxVideoSize(Int.MAX_VALUE, height).setMinVideoSize(0, height * 2 / 3).build()
    player.volume = if (sound && !SilentTest.on) 1f else 0f
    player.repeatMode = Player.REPEAT_MODE_ONE
    player.setMediaItem(MediaItem.fromUri(film))
    player.playWhenReady = true
    player.prepare()
    return watched
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun TwoVideosTestScreen(film: String) {
    val context = LocalContext.current
    val view = LocalView.current
    val (first, second) = remember { TwoVideosTest.asked() ?: (720 to 720) }
    val both = remember { listOf(watched(context, first, true, film), watched(context, second, false, film)) }
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            both.forEach { it.player.release() }
        }
    }
    LaunchedEffect(Unit) {
        val decoders = hardwareDecoders()
        Log.i(TAG, "decoders at once: H.264 $decoders, HEVC ${hardwareDecoders(MediaFormat.MIMETYPE_VIDEO_HEVC)}")
        val manager = context.getSystemService(ActivityManager::class.java)
        var low = false
        while (true) {
            delay(LOOK_EVERY_MS)
            val memory = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
            low = low || memory.availMem < memory.threshold
            val shown = both.sumOf { it.player.videoDecoderCounters?.renderedOutputBufferCount ?: 0 }
            val dropped = both.sumOf { it.player.videoDecoderCounters?.droppedBufferCount ?: 0 }
            val reading = MultiviewReading(decoders, both.any { it.error != null }, shown, dropped, low)
            Log.i(TAG, both.joinToString(" | ") { w ->
                val c = w.player.videoDecoderCounters
                "${w.player.videoFormat?.height}p state ${w.player.playbackState} at ${w.player.currentPosition / 1000}s shown ${c?.renderedOutputBufferCount} dropped ${c?.droppedBufferCount} ${w.error.orEmpty()}"
            } + " | free ${memory.availMem / 1_000_000} MB of line ${memory.threshold / 1_000_000} | ${multiviewSupport(reading)}")
        }
    }
    Row(Modifier.fillMaxSize().background(Color.Black), verticalAlignment = Alignment.CenterVertically) {
        both.forEach { w ->
            AndroidView(factory = { SurfaceView(it).also(w.player::setVideoSurfaceView) }, modifier = Modifier.weight(1f).aspectRatio(16f / 9f))
        }
    }
}
