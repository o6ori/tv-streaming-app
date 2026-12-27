package com.nuvio.tv.ui.screens.sports

import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.sports.LiveRequest
import com.nuvio.tv.core.sports.MultiviewSupport
import com.nuvio.tv.core.sports.TwoGamesController
import com.nuvio.tv.core.sports.TwoGamesLayout
import com.nuvio.tv.core.sports.TwoGamesState
import com.nuvio.tv.core.sports.hardwareDecoders
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

private const val BUTTONS_STAY_MS = 6_000L
private const val LOOK_EVERY_MS = 10_000L

/** Two games at once where the box can play them, and one at a time with the other a press away where it can't. */
@Composable
fun TwoGamesScreen(requests: List<LiveRequest>, onLeave: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val controller = remember { TwoGamesController(if (hardwareDecoders() >= 2) MultiviewSupport.TWO else MultiviewSupport.SWITCH_ONLY) }
    val players = remember { TwoGamesPlayers(requests, controller) { _, trouble -> LiveGamePlayer(context, scope, trouble) } }
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    TwoGamesPage(requests.map { it.title }, controller, players, onLeave)
}

private class Place(val x: Dp, val y: Dp, val width: Dp)

/** Where game [index] stands on a page of [width] by [height], or null when it is not on it. */
private fun place(state: TwoGamesState, index: Int, width: Dp, height: Dp): Place? {
    val alone = state.oneAtATime || state.full != null || state.open.size < 2
    return when {
        alone -> Place(0.dp, 0.dp, width).takeIf { state.plays(index) }
        state.layout == TwoGamesLayout.SIDE_BY_SIDE -> (width / 2).let { Place(it * index, (height - it * 9 / 16) / 2, it) }
        index == state.large -> (width * 0.68f).let { Place(0.dp, (height - it * 9 / 16) / 2, it) }
        else -> (width * 0.32f).let { Place(width - it, (height - it * 9 / 16) / 2, it) }
    }
}

@Composable
internal fun TwoGamesPage(titles: List<String>, controller: TwoGamesController, players: TwoGamesPlayers, onLeave: () -> Unit) {
    val state by controller.state.collectAsStateWithLifecycle()
    val playing by players.playing.collectAsStateWithLifecycle()
    val out by players.out.collectAsStateWithLifecycle()
    val pictures = remember { List(2) { FocusRequester() } }
    val layoutButton = remember { FocusRequester() }
    var pressed by remember { mutableIntStateOf(0) }
    var words by remember { mutableStateOf(true) }
    LaunchedEffect(state) {
        players.sync()
        if (state.done) onLeave()
    }
    LifecycleStartEffect(players) {
        players.show(true)
        onStopOrDispose { players.show(false) }
    }
    LaunchedEffect(players) {
        while (true) {
            delay(LOOK_EVERY_MS)
            players.look()
        }
    }
    LaunchedEffect(pressed, state.lostSecond) {
        words = true
        delay(BUTTONS_STAY_MS)
        words = false
    }
    val single = state.oneAtATime || state.full != null || state.open.size < 2
    // Changing the layout from its button leaves the remote on the button.
    LaunchedEffect(single, state.open, if (single) state.heard else -1) { pictures[state.heard].requestFocusAfterFrames() }
    BackHandler { if (!controller.back()) onLeave() }

    fun press(index: Int) = when {
        index in out -> players.retry(index)
        state.oneAtATime -> controller.swap()
        state.full != null -> { controller.back(); Unit }
        state.open.size > 1 -> controller.enlarge(index)
        else -> Unit
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) pressed++
            val aside = event.key == Key.DirectionLeft || event.key == Key.DirectionRight
            if (single && state.open.size > 1 && aside) {
                if (event.type == KeyEventType.KeyDown) controller.swap()
                true
            } else false
        }
    ) {
        repeat(2) { index ->
            val place = place(state, index, maxWidth, maxHeight) ?: return@repeat
            key(index) {
                var focused by remember { mutableStateOf(false) }
                Box(
                    Modifier.absoluteOffset(place.x, place.y).size(place.width, place.width * 9 / 16)
                        .focusRequester(pictures[index])
                        .onFocusChanged {
                            focused = it.isFocused
                            if (it.isFocused) controller.hear(index)
                        }
                        .then(if (focused && !single) Modifier.border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs)) else Modifier)
                        .onOk { press(index) }.focusable()
                        .padding(if (single) 0.dp else 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    (playing[index] as? LiveGamePlayer)?.let { Picture(it) }
                    if (index in out) Text(
                        stringResource(R.string.sports_two_no_link), Modifier.padding(16.dp),
                        color = NuvioTheme.colors.TextPrimary, style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
        if (words) Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 40.dp, vertical = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            val other = titles[1 - state.heard]
            Text(
                titles[state.heard], Modifier.weight(1f), color = NuvioTheme.colors.TextPrimary, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val hint = when {
                state.lostSecond -> stringResource(R.string.sports_two_lost, other)
                state.oneAtATime && state.open.size > 1 -> stringResource(R.string.sports_two_other, other)
                else -> null
            }
            if (hint != null) Text(hint, color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        }
        if (!single) Row(
            // Kept in place while out of sight, so that Down always leads somewhere.
            Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp).drawWithContent { if (words) drawContent() }
                // From the right game the nearest button would be the one that closes it.
                .focusProperties { onEnter = { layoutButton.requestFocus() } }.focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            val sideBySide = state.layout == TwoGamesLayout.SIDE_BY_SIDE
            Pill(
                stringResource(if (sideBySide) R.string.sports_two_large else R.string.sports_two_side),
                { controller.setLayout(if (sideBySide) TwoGamesLayout.LARGE_AND_SMALL else TwoGamesLayout.SIDE_BY_SIDE) },
                Modifier.focusRequester(layoutButton)
            )
            Pill(stringResource(R.string.sports_two_swap), { controller.swap() })
            Pill(stringResource(R.string.sports_two_close, titles[state.heard]), { controller.close(state.heard) })
        }
    }
}

/** OK pressed and let go here. Letting go alone may still belong to the page before. */
@Composable
private fun Modifier.onOk(action: () -> Unit): Modifier {
    var down by remember { mutableStateOf(false) }
    return onKeyEvent { event ->
        if (event.key != Key.DirectionCenter && event.key != Key.Enter && event.key != Key.NumPadEnter) return@onKeyEvent false
        if (event.type == KeyEventType.KeyDown) down = true
        else if (down) {
            down = false
            action()
        }
        true
    }
}

@Composable
private fun Picture(game: LiveGamePlayer) = key(game) {
    AndroidView(
        factory = { SurfaceView(it).also(game.player::setVideoSurfaceView) },
        onRelease = { game.player.clearVideoSurfaceView(it) },
        modifier = Modifier.fillMaxSize()
    )
}
