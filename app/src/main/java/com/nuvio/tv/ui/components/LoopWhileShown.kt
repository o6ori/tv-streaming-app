package com.nuvio.tv.ui.components

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.MotionDurationScale
import com.nuvio.tv.ui.navigation.LocalPageShown
import com.nuvio.tv.ui.navigation.awaitShown

/**
 * Goes from [from] to [to] at an even pace, over and over, while the page it is on can be seen. An infinite transition
 * would go on behind a page that is only kept built, and takes a frame's work from the page in front sixty times a second.
 */
@Composable
internal fun rememberLoopWhileShown(from: Float, to: Float, durationMillis: Int): State<Float> {
    val shown = LocalPageShown.current
    val value = remember(from) { mutableFloatStateOf(from) }
    LaunchedEffect(shown, value, to, durationMillis) {
        val stretch = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        // Animations are turned off on the device: stand still.
        if (stretch == 0f) return@LaunchedEffect
        val length = durationMillis * 1_000_000.0 * stretch
        while (true) {
            shown.awaitShown()
            val start = withInfiniteAnimationFrameNanos { it }
            while (shown.value) withInfiniteAnimationFrameNanos { now ->
                value.floatValue = from + (to - from) * ((now - start) % length / length).toFloat()
            }
        }
    }
    return value
}
