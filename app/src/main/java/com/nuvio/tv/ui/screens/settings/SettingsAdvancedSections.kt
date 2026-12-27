package com.nuvio.tv.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R

/** The Playback sections a beginner has no use for. */
internal val PlaybackSection.advanced: Boolean
    get() = when (this) {
        PlaybackSection.STREAM_SELECTION,
        PlaybackSection.UP_NEXT,
        PlaybackSection.SKIP_SEGMENTS,
        PlaybackSection.AUDIO,
        PlaybackSection.SUBTITLES -> false
        PlaybackSection.PLAYER,
        PlaybackSection.PLAYER_INTERFACE,
        PlaybackSection.REMOTE_BUTTONS,
        PlaybackSection.VIDEO,
        PlaybackSection.BUFFER_NETWORK,
        PlaybackSection.P2P -> true
    }

/** The Layout sections a beginner has no use for. */
internal val LayoutSection.advanced: Boolean
    get() = when (this) {
        LayoutSection.HOME_LAYOUT,
        LayoutSection.HOME_CONTENT,
        LayoutSection.CONTINUE_WATCHING,
        LayoutSection.POSTER_CARD,
        LayoutSection.DETAIL_PAGE -> false
        LayoutSection.SIDEBAR,
        LayoutSection.CALENDAR,
        LayoutSection.FOCUSED_POSTER,
        LayoutSection.CARD_DEPTH,
        LayoutSection.CUSTOM_POSTERS,
        LayoutSection.STREAMS -> true
    }

/** A page's sections as listed: the everyday ones, the Advanced row (null) and, once opened, the rest. */
internal fun <T : Any> listedSections(sections: List<T>, open: Boolean, advanced: (T) -> Boolean): List<T?> {
    val (later, first) = sections.partition(advanced)
    return when {
        later.isEmpty() -> first
        open -> first + null + later
        else -> first + null
    }
}

internal const val SETTINGS_ADVANCED_ROW_TAG = "settings_advanced_row"

@Composable
internal fun SettingsAdvancedRow(explanation: String, open: Boolean, onToggle: () -> Unit) {
    SettingsActionRow(
        title = stringResource(R.string.settings_sections_advanced),
        subtitle = explanation,
        value = stringResource(if (open) R.string.layout_open else R.string.layout_closed),
        onClick = onToggle,
        leadingIcon = Icons.Default.Tune,
        trailingIcon = if (open) Icons.Default.ExpandMore else Icons.AutoMirrored.Filled.KeyboardArrowRight,
        modifier = Modifier.testTag(SETTINGS_ADVANCED_ROW_TAG)
    )
}
