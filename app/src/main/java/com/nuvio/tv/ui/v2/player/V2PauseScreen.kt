package com.nuvio.tv.ui.v2.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.ScoutRating
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.scout.ScoutRatingIcon
import com.nuvio.tv.ui.scout.labelRes
import com.nuvio.tv.ui.screens.player.TrackInfo
import com.nuvio.tv.ui.screens.player.hideUnderSeekThumbnails

/** One choice under the timeline: what it is set to, in words. */
@Immutable
internal data class PauseChoice(
    val label: String,
    val focus: FocusRequester,
    val hold: (() -> Unit)? = null,
    val onFocused: () -> Unit = {},
    val open: () -> Unit
)

@Immutable
internal data class PauseTitle(val name: String, val episode: String?, val logo: String?)

/** What the pause screen says about the chosen audio: the language, else the track's own name. */
internal fun pauseAudioLabel(track: TrackInfo?, languageName: (String) -> String): String? {
    if (track == null) return null
    return track.language?.takeIf { it.isNotBlank() && it != "und" }?.let(languageName) ?: track.name.takeIf(String::isNotBlank)
}

/** The deck gives way to the pause screen once the viewer has paused, not while a picture is on its way or it is live. */
internal fun showsPauseScreen(playing: Boolean, bufferingToPlay: Boolean, live: Boolean, ended: Boolean): Boolean =
    !playing && !bufferingToPlay && !live && !ended

private val PillRest = Color(0x99808089)
private val PillFocused = Color.White

/**
 * The film stands still behind it: ways out at the top left, what is on at the top right, the logo with the three thumbs
 * in the middle, and Play, the timeline and the choices of audio and subtitles at the bottom.
 */
@Composable
internal fun V2PauseScreen(
    title: PauseTitle,
    rating: ScoutRating?,
    onRate: ((ScoutRating?) -> Unit)?,
    choices: List<PauseChoice>,
    playFocus: FocusRequester,
    progressFocus: FocusRequester,
    restartFocus: FocusRequester,
    nextFocus: FocusRequester,
    /** Up from the Skip button leads here. */
    aboveSkipFocus: FocusRequester,
    skipFocus: FocusRequester?,
    onBack: () -> Unit,
    onRestart: () -> Unit,
    onNext: (() -> Unit)?,
    onPlay: () -> Unit,
    onPlayFocused: () -> Unit,
    onInteraction: () -> Unit,
    middleShown: Boolean,
    middleModifier: Modifier,
    timelineModifier: Modifier,
    elapsed: @Composable () -> Unit,
    remaining: @Composable () -> Unit,
    timeline: @Composable (up: FocusRequester, down: FocusRequester) -> Unit
) {
    val rateFocus = remember { FocusRequester() }
    val rateShown = middleShown && onRate != null
    val aboveBar = skipFocus ?: if (rateShown) rateFocus else restartFocus
    val firstChoice = choices.firstOrNull()?.focus ?: FocusRequester.Cancel
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)).padding(horizontal = 44.dp, vertical = 28.dp)) {
        Row(Modifier.align(Alignment.TopStart), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val down = if (rateShown) rateFocus else playFocus
            PauseIcon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.pause_screen_back), onBack, onInteraction,
                Modifier.focusProperties { this.down = down })
            PauseIcon(Icons.Default.Replay, stringResource(R.string.player_pill_restart), onRestart, onInteraction,
                Modifier.focusRequester(restartFocus).focusRequester(aboveSkipFocus).focusProperties { this.down = down })
            if (onNext != null) PauseIcon(Icons.Default.SkipNext, stringResource(R.string.player_pill_next_episode), onNext, onInteraction,
                Modifier.focusRequester(nextFocus).focusProperties { this.down = down })
        }
        Column(Modifier.align(Alignment.TopEnd).width(360.dp), horizontalAlignment = Alignment.End) {
            Text(title.name, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, textAlign = TextAlign.End),
                color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            title.episode?.let {
                Text(it, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, textAlign = TextAlign.End),
                    color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
            if (middleShown) Column(middleModifier.hideUnderSeekThumbnails().padding(bottom = 26.dp)) {
                PauseLogo(title)
                if (onRate != null) {
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ScoutRating.entries.forEachIndexed { index, thumb ->
                            PausePill(
                                label = stringResource(thumb.labelRes()),
                                onClick = { onRate(if (rating == thumb) null else thumb) },
                                onFocused = onInteraction,
                                picked = rating == thumb,
                                leading = { ScoutRatingIcon(thumb, 16.dp) },
                                modifier = Modifier
                                    .then(if (index == 0) Modifier.focusRequester(rateFocus) else Modifier)
                                    .focusProperties { up = restartFocus; down = playFocus }
                            )
                        }
                    }
                    Text(stringResource(R.string.pause_screen_rate_hint), style = MaterialTheme.typography.bodyMedium,
                        color = Color.White, modifier = Modifier.padding(top = 10.dp))
                }
            }
            Row(timelineModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PausePlay(onPlay, { onPlayFocused(); onInteraction() }, Modifier.focusRequester(playFocus)
                    .focusProperties { up = aboveBar; right = progressFocus; down = firstChoice })
                Spacer(Modifier.width(18.dp))
                elapsed()
                Box(Modifier.weight(1f).padding(horizontal = 14.dp)) { timeline(aboveBar, firstChoice) }
                remaining()
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                choices.forEach { choice ->
                    PausePill(choice.label, choice.open, { choice.onFocused(); onInteraction() }, onLongClick = choice.hold,
                        modifier = Modifier.focusRequester(choice.focus).focusProperties { up = playFocus })
                }
            }
        }
    }
}

@Composable
private fun PauseLogo(title: PauseTitle) {
    var failed by remember(title.logo) { mutableStateOf(false) }
    if (!title.logo.isNullOrBlank() && !failed && !com.nuvio.tv.ui.components.titlesAsText()) {
        AsyncImage(title.logo, title.name, Modifier.sizeIn(maxWidth = 320.dp, maxHeight = 96.dp),
            contentScale = ContentScale.Fit, alignment = Alignment.CenterStart, onError = { failed = true })
    } else {
        Text(title.name, style = com.nuvio.tv.ui.components.titleStyle(MaterialTheme.typography.displayMedium), color = Color.White,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.sizeIn(maxWidth = 520.dp))
    }
}

/** A bare icon whose name shows under it while it has the focus. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PauseIcon(icon: ImageVector, label: String, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(76.dp)) {
        Button(onClick,
            modifier = modifier.size(40.dp).onFocusChanged { focused = it.isFocused; if (focused) onFocused() }
                .semantics { contentDescription = label },
            scale = ButtonDefaults.scale(focusedScale = 1f), shape = ButtonDefaults.shape(CircleShape),
            colors = ButtonDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = PillFocused,
                contentColor = Color.White, focusedContentColor = Color.Black),
            contentPadding = PaddingValues(0.dp)) { Icon(icon, null, Modifier.size(26.dp)) }
        Text(if (focused) label else "", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
            color = Color.White, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PausePlay(onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier) {
    val label = stringResource(R.string.player_pill_play)
    Button(onClick,
        modifier = modifier.size(48.dp).onFocusChanged { if (it.isFocused) onFocused() }.semantics { contentDescription = label },
        scale = ButtonDefaults.scale(focusedScale = 1.08f), shape = ButtonDefaults.shape(CircleShape),
        colors = ButtonDefaults.colors(containerColor = PillRest, focusedContainerColor = PillFocused,
            contentColor = Color.White, focusedContentColor = Color.Black),
        contentPadding = PaddingValues(0.dp)) { Icon(Icons.Default.PlayArrow, null, Modifier.size(30.dp)) }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PausePill(label: String, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier,
    picked: Boolean = false, onLongClick: (() -> Unit)? = null, leading: (@Composable () -> Unit)? = null) {
    Button(onClick, onLongClick = onLongClick,
        modifier = modifier.height(34.dp).onFocusChanged { if (it.isFocused) onFocused() }.semantics { selected = picked },
        scale = ButtonDefaults.scale(focusedScale = 1f), shape = ButtonDefaults.shape(CircleShape),
        colors = ButtonDefaults.colors(containerColor = if (picked) Color(0xFFE6E6E6) else PillRest, focusedContainerColor = PillFocused,
            contentColor = if (picked) Color.Black else Color.White, focusedContentColor = Color.Black),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp)) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(8.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
