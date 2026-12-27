package com.nuvio.tv.ui.navigation

import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.SubcomposeLayoutState
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** How long a piece may hold the screen thread before a press or a frame gets in. */
private const val PIECE_NS = 6_000_000L
/** A press is being answered: what nobody sees yet waits that long. */
private const val AFTER_KEY_MS = 400L
/** Longer than most look-ups take. After that the page shows for itself that it waits. */
private const val KNOWN_MAX_MS = 1_200L

/**
 * [content], built a few milliseconds at a time while [shown] is false. A page built at once holds a Fire TV Stick up for
 * a second, and a press meanwhile waits for all of it. When the page is shown before it is whole, [cover] stands in for
 * it while the rest is built; without one, what is missing is built in one go. [known] is waited for first, though not for
 * long: a page built before it knows what to show is built twice, and the second time in one go.
 */
@Composable
internal fun BuiltInPieces(
    shown: Boolean,
    modifier: Modifier = Modifier,
    cover: (@Composable () -> Unit)? = null,
    known: (suspend () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val state = remember { SubcomposeLayoutState() }
    var whole by remember { mutableStateOf(shown && cover == null) }
    val space = remember { arrayOfNulls<Constraints>(1) }
    val covered = cover != null && shown && !whole
    val waitedFor by rememberUpdatedState(shown)
    val pressed = remember { arrayOfNulls<KeyEvent>(1) }
    val view = LocalView.current
    if (!whole) LaunchedEffect(state) {
        if (known != null) withTimeoutOrNull(KNOWN_MAX_MS) { known() }
        val build = state.createPausedPrecomposition(PAGE, content)
        while (!build.isComplete) {
            view.afterWaitingWork()
            while (!waitedFor && RemoteIdle.forMs() < AFTER_KEY_MS) delay(AFTER_KEY_MS - RemoteIdle.forMs().coerceAtLeast(0L))
            val end = System.nanoTime() + PIECE_NS
            build.resume { System.nanoTime() >= end }
        }
        // Nothing may come in between: a change to what the page shows would make it incomplete again, and that is a crash.
        val made = build.apply()
        // Measuring takes as long again. By itself it can be done before the page has a place on the screen.
        space[0]?.let { room ->
            repeat(made.placeablesCount) { part ->
                view.afterWaitingWork()
                made.premeasure(part, room)
            }
        }
        view.afterWaitingWork()
        whole = true
    }
    // Play pressed on the cover is meant for the page: it gets the press as soon as it can take one.
    if (whole) LaunchedEffect(state) {
        val press = pressed[0] ?: return@LaunchedEffect
        pressed[0] = null
        repeat(FRAMES_TO_FOCUS) { withFrameNanos {} }
        view.dispatchKeyEvent(press)
        view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, press.keyCode))
    }
    Box(modifier) {
        SubcomposeLayout(state, Modifier.fillMaxSize()) { constraints ->
            space[0] = constraints
            val parts = if (whole || (shown && cover == null)) subcompose(PAGE, content).map { it.measure(constraints) } else emptyList()
            layout(constraints.maxWidth, constraints.maxHeight) { parts.forEach { it.place(0, 0) } }
        }
        if (covered) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(focus) { runCatching { focus.requestFocus() } }
            Box(
                Modifier
                    .fillMaxSize()
                    .focusRequester(focus)
                    .onPreviewKeyEvent { event ->
                        val key = event.nativeKeyEvent
                        if (key.keyCode == KeyEvent.KEYCODE_BACK) return@onPreviewKeyEvent false
                        if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0 && key.keyCode in OK_KEYS) pressed[0] = KeyEvent(key)
                        key.keyCode in OK_KEYS || key.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT
                    }
                    .focusable()
            ) { cover?.invoke() }
        }
    }
}

private val OK_KEYS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
private const val FRAMES_TO_FOCUS = 4
private const val PAGE = "page"

/** Goes on behind the key presses and frames that wait already. */
private suspend fun View.afterWaitingWork() = suspendCancellableCoroutine { rest ->
    val goOn = Runnable { rest.resume(Unit) }
    rest.invokeOnCancellation { removeCallbacks(goOn) }
    if (!post(goOn)) rest.cancel()
}
