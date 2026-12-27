@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.WatchedTitlesMode
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.components.WatchedMarker
import com.nuvio.tv.ui.components.WatchedPosterVeil
import com.nuvio.tv.ui.theme.NuvioTheme

/** Small pictures of what a setting changes. They are drawn from plain shapes, so they cost nothing to load. */
internal object SettingsPreviewTags {
    const val POSTERS = "settings_preview_posters"
    const val POSTER = "settings_preview_poster"
    const val ROWS = "settings_preview_rows"
    const val WATCHED = "settings_preview_watched"
    const val SKIP = "settings_preview_skip"
}

/** Null reads the TV's own animation setting; tests set it. */
internal val LocalPreviewMotion = compositionLocalOf<Boolean?> { null }

private fun Context.animationsOn(): Boolean =
    Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

/** A preview moves only when its setting changes, and jumps straight to the new look when animations are off on the TV. */
@Composable
private fun previewChange(): AnimationSpec<Dp> {
    val context = LocalContext.current
    val moves = LocalPreviewMotion.current ?: remember(context) { context.animationsOn() }
    return if (moves) tween(PREVIEW_CHANGE_MS) else snap()
}

private const val PREVIEW_CHANGE_MS = 220
private const val PREVIEW_POSTER_SCALE = 0.5f

private val PosterShades = listOf(
    listOf(Color(0xFF3D5A80), Color(0xFF1B2A41)),
    listOf(Color(0xFF7D4F50), Color(0xFF2E1A1B)),
    listOf(Color(0xFF4F6D5A), Color(0xFF1C2B22)),
    listOf(Color(0xFF6B5B95), Color(0xFF241E36)),
    listOf(Color(0xFF8A6F3C), Color(0xFF2D2413))
)

private fun shade(index: Int): Brush = Brush.verticalGradient(PosterShades[index % PosterShades.size])

@Composable
private fun PreviewFrame(tag: String, height: Dp, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = modifier
            .testTag(tag)
            .fillMaxWidth()
            .padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.xs)
            .height(height)
            .clip(RoundedCornerShape(NuvioTheme.radii.md))
            .background(NuvioTheme.colors.Background)
            .padding(NuvioTheme.spacing.md),
        content = content
    )
}

/** Posters in the chosen width and corners, half the size they have on Home, so all choices fit side by side. */
@Composable
internal fun PosterStylePreview(widthDp: Int, cornerRadiusDp: Int, labels: Boolean, modifier: Modifier = Modifier) {
    val change = previewChange()
    val width by animateDpAsState((widthDp * PREVIEW_POSTER_SCALE).dp, change, label = "previewPosterWidth")
    val corner by animateDpAsState((cornerRadiusDp * PREVIEW_POSTER_SCALE).dp, change, label = "previewPosterCorner")
    PreviewFrame(SettingsPreviewTags.POSTERS, height = 170.dp, modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            repeat(PosterShades.size) { index ->
                Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                    Box(
                        Modifier
                            .then(if (index == 0) Modifier.testTag(SettingsPreviewTags.POSTER) else Modifier)
                            .size(width, width * 1.5f)
                            .clip(RoundedCornerShape(corner))
                            .background(shade(index))
                    )
                    if (labels) PreviewLine(width * 0.7f)
                }
            }
        }
    }
}

/** Home's row: the poster the remote rests on is wide and carries the title, the rest stay narrow. */
@Composable
internal fun RowStylePreview(cornerRadiusDp: Int, labels: Boolean, modifier: Modifier = Modifier) {
    val corner by animateDpAsState((cornerRadiusDp * PREVIEW_POSTER_SCALE).dp, previewChange(), label = "previewRowCorner")
    val shape = RoundedCornerShape(corner)
    PreviewFrame(SettingsPreviewTags.ROWS, height = 150.dp, modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                Box(
                    modifier = Modifier
                        .size(160.dp, 90.dp)
                        .clip(shape)
                        .background(shade(0))
                        .border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape),
                    contentAlignment = Alignment.BottomStart
                ) {
                    PreviewLine(70.dp, Modifier.padding(NuvioTheme.spacing.sm), strong = true)
                }
                PreviewLine(120.dp)
                PreviewLine(90.dp)
            }
            repeat(PosterShades.size - 1) { index ->
                Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                    Box(Modifier.size(60.dp, 90.dp).clip(shape).background(shade(index + 1)))
                    if (labels) PreviewLine(42.dp)
                }
            }
        }
    }
}

/** Four posters, the second one watched: marked, dimmed as well, or gone. */
@Composable
internal fun WatchedMarksPreview(mode: WatchedTitlesMode, modifier: Modifier = Modifier) {
    PreviewFrame(SettingsPreviewTags.WATCHED, height = 122.dp, modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            repeat(PosterShades.size - 1) { index ->
                val watched = index == 1
                if (watched && mode == WatchedTitlesMode.HIDE) return@repeat
                Box(Modifier.size(65.dp, 98.dp).clip(RoundedCornerShape(NuvioTheme.radii.sm)).background(shade(index))) {
                    if (watched) {
                        if (mode == WatchedTitlesMode.DIM) WatchedPosterVeil(focused = false, modifier = Modifier.matchParentSize())
                        WatchedMarker(Modifier.align(Alignment.TopEnd).padding(NuvioTheme.spacing.xs), size = 16.dp, iconSize = 14.dp)
                    }
                }
            }
        }
    }
}

/** The player's corner with the skip button, or without it when the button is switched off. */
@Composable
internal fun SkipButtonPreview(shown: Boolean, modifier: Modifier = Modifier) {
    PreviewFrame(SettingsPreviewTags.SKIP, height = 110.dp, modifier = modifier) {
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(NuvioTheme.radii.sm)).background(shade(0)))
        if (shown) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(NuvioTheme.spacing.md)
                    .clip(RoundedCornerShape(NuvioTheme.radii.md))
                    .background(Color.White)
                    .padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
            ) {
                Icon(Icons.Default.SkipNext, contentDescription = null, tint = PreviewInk, modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.skip_intro), style = MaterialTheme.typography.labelMedium, color = PreviewInk)
            }
        }
    }
}

private val PreviewInk = Color(0xFF16161A)

@Composable
private fun PreviewLine(width: Dp, modifier: Modifier = Modifier, strong: Boolean = false) {
    Box(
        modifier
            .width(width)
            .height(if (strong) 8.dp else 5.dp)
            .clip(RoundedCornerShape(50))
            .background(if (strong) Color.White.copy(alpha = 0.9f) else NuvioTheme.colors.TextTertiary)
    )
}
