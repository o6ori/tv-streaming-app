package com.nuvio.tv.ui.screens.player

/** Called before a jump the viewer made, so the subtitles load together with the new spot. */
internal fun PlayerRuntimeController.showSubtitlesOnRewind(targetMs: Long) {
    val state = _uiState.value
    // A server's subtitles are drawn into the picture: switching them restarts the stream.
    if (state.serverSubtitleTracks.isNotEmpty() || state.isServerStream) return
    val pick = subtitlesToggle(state, restore = null)
    val show = rewindSubtitles.onSeek(
        fromMs = currentPlaybackPositionMs() ?: return,
        toMs = targetMs,
        subtitlesOn = pick is SubtitlesToggle.Off || pick == SubtitlesToggle.Unavailable,
        enabled = subtitlesOnRewindSetting,
        stream = currentStreamUrl
    )
    if (!show) return
    when (pick) {
        is SubtitlesToggle.OnTrack -> selectSubtitleTrack(pick.track.index)
        is SubtitlesToggle.OnAddon -> selectAddonSubtitle(pick.subtitle)
        else -> Unit
    }
}

internal fun PlayerRuntimeController.endSubtitlesOnRewind(positionMs: Long) {
    if (rewindSubtitles.onPosition(positionMs, currentStreamUrl)) disableSubtitles()
}
