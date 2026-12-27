@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.CombinedRating
import com.nuvio.tv.domain.model.MDBListRatings
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.theme.NuvioTheme
import java.util.Locale

/** One score for the title; OK shows what each source says. */
@Composable
fun CombinedRatingButton(
    combined: CombinedRating,
    ratings: MDBListRatings,
    order: List<String>,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {}
) {
    var open by remember { mutableStateOf(false) }
    val score = String.format(Locale.getDefault(), "%.1f", combined.outOfTen)
    val from = pluralStringResource(R.plurals.combined_rating_from, combined.sources, combined.sources)
    val shape = RoundedCornerShape(percent = 50)
    Surface(
        onClick = { open = true },
        modifier = modifier
            .onFocusChanged { if (it.isFocused) onFocused() }
            .semantics { contentDescription = "$score, $from" },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.10f),
            contentColor = NuvioTheme.colors.TextPrimary,
            focusedContainerColor = com.nuvio.tv.ui.v2.components.arcControlFocusFill(NuvioTheme.colors.Secondary),
            focusedContentColor = com.nuvio.tv.ui.v2.components.arcControlFocusContent(NuvioTheme.colors.OnSecondary)
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(score, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(from, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
    if (open) EachSource(ratings, order, score, onDismiss = { open = false })
}

@Composable
private fun EachSource(ratings: MDBListRatings, order: List<String>, score: String, onDismiss: () -> Unit) {
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { close.requestFocusAfterFrames() }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.combined_rating_title, score), width = 420.dp) {
        order.forEach { provider ->
            val rating = getRatingValue(ratings, provider) ?: return@forEach
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(ratingSourceName(provider), style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextPrimary)
                RatingBadge(provider = provider, rating = rating, ratings = ratings)
            }
        }
        Spacer(Modifier.size(12.dp))
        SettingsDialogActionButton(
            text = stringResource(R.string.action_close),
            onClick = onDismiss,
            primary = true,
            modifier = Modifier.fillMaxWidth().focusRequester(close)
        )
    }
}

@Composable
private fun ratingSourceName(provider: String): String = when (provider) {
    "imdb" -> "IMDb"
    "trakt" -> "Trakt"
    "tmdb" -> "TMDB"
    "letterboxd" -> "Letterboxd"
    "tomatoes" -> stringResource(R.string.combined_rating_critics)
    "audience" -> stringResource(R.string.combined_rating_viewers)
    "metacritic" -> "Metacritic"
    "mal" -> "MyAnimeList"
    else -> provider
}
