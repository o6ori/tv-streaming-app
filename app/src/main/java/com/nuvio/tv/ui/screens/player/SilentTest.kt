package com.nuvio.tv.ui.screens.player

import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer

/**
 * `setprop debug.arc.silent 1` plays films without any sound, for tests at night: over HDMI the box sends Dolby sound
 * out as it is, and its own volume does nothing.
 */
internal object SilentTest {
    val on: Boolean by lazy {
        runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.arc.silent") as? String
        }.getOrNull() == "1"
    }

    fun apply(player: ExoPlayer) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
    }
}
