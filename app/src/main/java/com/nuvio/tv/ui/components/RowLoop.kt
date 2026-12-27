package com.nuvio.tv.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch

/** Whether a press onwards goes back to the row's first card: from the last of several, and not while the key is held. */
internal fun rowLoops(focused: Int, count: Int, held: Boolean): Boolean = !held && count > 1 && focused == count - 1

/**
 * A press onwards on a row's last card goes back to its first one. Holding the key only runs to the end, so that a row
 * never spins. [count] is 0 for a row that is still getting more cards.
 */
@Composable
internal fun Modifier.loopsToStart(
    list: LazyListState,
    focused: () -> Int,
    count: () -> Int,
    first: () -> FocusRequester?
): Modifier {
    val scope = rememberCoroutineScope()
    val onwards = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Key.DirectionLeft else Key.DirectionRight
    val nowFocused by rememberUpdatedState(focused)
    val nowCount by rememberUpdatedState(count)
    val nowFirst by rememberUpdatedState(first)
    return then(remember(list, onwards) {
        Modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown || event.key != onwards) return@onPreviewKeyEvent false
            if (!rowLoops(nowFocused(), nowCount(), held = event.nativeKeyEvent.repeatCount > 0)) return@onPreviewKeyEvent false
            scope.launch {
                list.scrollToItem(0)
                // The first card may only be there a frame or two after the row stands at its start again.
                for (frame in 0 until 6) {
                    if (runCatching { nowFirst()?.requestFocus() == true }.getOrDefault(false)) break
                    withFrameNanos { }
                }
            }
            true
        }
    })
}
