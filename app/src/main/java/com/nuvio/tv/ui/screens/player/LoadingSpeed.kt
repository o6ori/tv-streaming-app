package com.nuvio.tv.ui.screens.player

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** How fast the film comes in while it loads. Nothing is said before a full second of data. */
internal class LoadingSpeed {
    private var startedAtMs = NOT_STARTED
    private var startBytes = 0L
    private var lastBytes = 0L

    /** [bytes] is the running total of the source playing now; a new source starts from zero again. */
    fun sample(nowMs: Long, bytes: Long): Double? {
        if (bytes <= 0L || bytes < lastBytes) {
            startedAtMs = NOT_STARTED
            lastBytes = 0L
            if (bytes <= 0L) return null
        }
        if (startedAtMs == NOT_STARTED) {
            startedAtMs = nowMs
            startBytes = bytes
        }
        lastBytes = bytes
        val elapsed = nowMs - startedAtMs
        if (elapsed < ONE_SECOND_MS || bytes == startBytes) return null
        return (bytes - startBytes) * 8.0 / elapsed / 1_000.0
    }

    private companion object {
        const val ONE_SECOND_MS = 1_000L
        const val NOT_STARTED = -1L
    }
}

/** "84 Mbit/s", or null while there is nothing to say. */
@Composable
internal fun loadingSpeedText(readBytes: (() -> Long)?): String? {
    if (readBytes == null) return null
    val latest by rememberUpdatedState(readBytes)
    var mbits by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        val meter = LoadingSpeed()
        while (true) {
            // Below 1 Mbit/s a rounded number would read as nothing coming in.
            mbits = meter.sample(SystemClock.elapsedRealtime(), latest())?.roundToInt()?.takeIf { it >= 1 }
            delay(500)
        }
    }
    return mbits?.let { stringResource(R.string.player_loading_speed, it) }
}
