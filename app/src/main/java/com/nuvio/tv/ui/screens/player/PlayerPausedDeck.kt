package com.nuvio.tv.ui.screens.player

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.nuvio.tv.R
import com.nuvio.tv.data.local.PlayerControlAction
import com.nuvio.tv.data.local.PlayerControlLayout
import com.nuvio.tv.domain.model.ScoutFeature
import com.nuvio.tv.domain.model.ScoutTitle
import com.nuvio.tv.ui.scout.ScoutRatingViewModel
import com.nuvio.tv.ui.util.languageCodeToName
import com.nuvio.tv.ui.util.localizeEpisodeTitle
import com.nuvio.tv.ui.v2.player.PauseChoice
import com.nuvio.tv.ui.v2.player.PauseTitle
import com.nuvio.tv.ui.v2.player.V2PauseScreen
import com.nuvio.tv.ui.v2.player.V2PlayerActions
import com.nuvio.tv.ui.v2.player.pauseAudioLabel
import com.nuvio.tv.ui.v2.player.showsPauseScreen

/** Whether the pause screen stands in for the usual buttons; the menu behind "More" is only drawn with those. */
internal fun PlayerUiState.showsPausedDeck(hasTimeline: Boolean): Boolean = hasTimeline && !showMoreDialog &&
    showsPauseScreen(isPlaying, isExoBufferingWithPlayIntent, isLive, playbackEnded)

private val IN_THEIR_OWN_PLACE = setOf(PlayerControlAction.PLAY_PAUSE, PlayerControlAction.RESTART, PlayerControlAction.NEXT_EPISODE)

/** The buttons of the usual deck that become words under the timeline, in the order the viewer has them. */
internal fun pausedChoices(layout: PlayerControlLayout, available: Set<PlayerControlAction>): List<PlayerControlAction> =
    layout.focusOrder(playerControlDeckAvailable(layout, available, moreExpanded = false)) - IN_THEIR_OWN_PLACE

/** Where the remote lands: on what it left, when that is here, else on Play. */
internal fun pausedLanding(wanted: PlayerControlAction?, choices: List<PlayerControlAction>, next: Boolean): PlayerControlAction = when (wanted) {
    PlayerControlAction.RESTART -> wanted
    PlayerControlAction.NEXT_EPISODE -> if (next) wanted else PlayerControlAction.PLAY_PAUSE
    in choices -> checkNotNull(wanted)
    else -> PlayerControlAction.PLAY_PAUSE
}

@Composable
internal fun PlayerPausedDeck(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    layout: PlayerControlLayout,
    available: Set<PlayerControlAction>,
    focus: PlayerCustomFocusState,
    progressFocus: FocusRequester,
    skipFocus: FocusRequester?,
    aboveSkipFocus: FocusRequester,
    onSkipAnchorChanged: (Dp) -> Unit,
    onTitleBlockChanged: (ControlsTitleBlock?) -> Unit,
    actions: V2PlayerActions
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val shown = pausedChoices(layout, available)
    val next = PlayerControlAction.NEXT_EPISODE in available
    val panelOpen = state.panelOverPause()
    LaunchedEffect(Unit) { if (!panelOpen) focus.restore(layout, available) }
    LaunchedEffect(focus.requestGeneration, panelOpen) {
        if (focus.requestGeneration == 0 || panelOpen) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        runCatching { focus.target(pausedLanding(focus.requested, shown, next)).requestFocus() }
        focus.requestGeneration = 0
    }

    val name = state.contentName ?: state.title
    val episodeTitle = state.currentEpisodeTitle?.localizeEpisodeTitle(LocalContext.current)?.trim()?.takeIf(String::isNotEmpty)
    val episode = when {
        state.currentSeason == null || state.currentEpisode == null -> playerMovieYear(state.releaseYear).takeIf { state.contentType.equals("movie", ignoreCase = true) }
        episodeTitle == null -> stringResource(R.string.season_episode_format, state.currentSeason, state.currentEpisode)
        else -> stringResource(R.string.pause_screen_episode, state.currentSeason, state.currentEpisode, episodeTitle)
    }
    val audio = pauseAudioLabel(state.audioTracks.getOrNull(state.selectedAudioTrackIndex) ?: state.audioTracks.firstOrNull { it.isSelected }, ::languageCodeToName)
    val subtitle = state.selectedAddonSubtitle?.lang?.let(::languageCodeToName)
        ?: pauseAudioLabel(state.subtitleTracks.getOrNull(state.selectedSubtitleTrackIndex), ::languageCodeToName)
    val choices = shown.map { action ->
        PauseChoice(
            label = when (action) {
                PlayerControlAction.AUDIO -> audio
                PlayerControlAction.SUBTITLES -> if (subtitle == null) stringResource(R.string.pause_screen_subtitles_off)
                    else stringResource(R.string.pause_screen_subtitles, subtitle)
                else -> null
            } ?: playerControlLabel(action),
            focus = focus.target(action),
            hold = playerControlHold(action, actions),
            onFocused = { focus.lastFocused = action }
        ) {
            actions.interaction()
            focus.pendingReturn = action
            actionCallback(action, actions)()
        }
    }
    val ratings: ScoutRatingViewModel? = if (ScoutFeature.available) hiltViewModel() else null
    val profile = ratings?.profile?.collectAsState()?.value
    val rated = viewModel.scoutContentId?.takeIf { profile?.settings?.ratingsEnabled == true }
    V2PauseScreen(
        title = PauseTitle(name, episode, state.logo),
        rating = rated?.let { profile?.rating(it) },
        onRate = rated?.let { id ->
            { thumb ->
                ratings?.setRating(ScoutTitle(id, state.contentType ?: "movie", name), thumb)
                actions.interaction()
            }
        },
        choices = choices,
        playFocus = focus.target(PlayerControlAction.PLAY_PAUSE),
        progressFocus = progressFocus,
        restartFocus = focus.target(PlayerControlAction.RESTART),
        nextFocus = focus.target(PlayerControlAction.NEXT_EPISODE),
        aboveSkipFocus = aboveSkipFocus,
        skipFocus = skipFocus,
        onBack = actions.back,
        onRestart = { actions.seekToStart(); actions.playPause() },
        onNext = actions.playNext.takeIf { next },
        onPlay = actions.playPause,
        onPlayFocused = { focus.lastFocused = PlayerControlAction.PLAY_PAUSE },
        onInteraction = actions.interaction,
        middleShown = state.activeSkipInterval == null,
        middleModifier = Modifier.reportControlsTitleBlock(onTitleBlockChanged),
        timelineModifier = Modifier.onGloballyPositioned { coordinates ->
            if (view.height > 0) onSkipAnchorChanged(with(density) { (view.height - coordinates.positionInRoot().y).toDp() } + 12.dp)
        },
        elapsed = { PlayerElapsedTime(viewModel) },
        remaining = { PlayerRemainingTime(viewModel) }
    ) { up, down ->
        PlayerControlsProgressBarHost(viewModel, progressFocus, upFocusRequester = up, downFocusRequester = down,
            onFocused = actions.interaction, onClick = actions.playPause)
    }
}

/** Something that has the remote is open over the film, so the pause screen must not take it. */
internal fun PlayerUiState.panelOverPause(): Boolean = showStreamInfoOverlay || showEpisodesPanel || showChaptersPanel ||
    showSourcesPanel || showAudioOverlay || showSubtitleOverlay || showSubtitleStylePanel || showSubtitleTimingDialog ||
    showSubtitleDelayOverlay || showChoiceDialog || showPartyPanel || postPlayMode is PostPlayMode.StillWatching
