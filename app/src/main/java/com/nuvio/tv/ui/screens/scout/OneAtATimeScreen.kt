package com.nuvio.tv.ui.screens.scout

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import coil3.imageLoader
import coil3.request.ImageRequest
import com.nuvio.tv.R
import com.nuvio.tv.core.image.sizedHomeArtworkUrl
import com.nuvio.tv.core.scout.DiscoverDeck
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.v2.components.sidebarPageContent

/** One title on the whole page and the answers under it. The buttons never move or go, so the remote stays where it was. */
@Composable
fun OneAtATimeScreen(
    onOpenTitle: (id: String, type: String) -> Unit,
    viewModel: OneAtATimeViewModel = hiltViewModel()
) {
    val card by viewModel.card.collectAsStateWithLifecycle()
    val stage by viewModel.deck.stage.collectAsStateWithLifecycle()
    val next by viewModel.deck.next.collectAsStateWithLifecycle()
    val canUndo by viewModel.deck.canUndo.collectAsStateWithLifecycle()
    val liked by viewModel.liked.collectAsStateWithLifecycle()
    OneAtATimePage(
        card = card,
        stage = stage,
        nextPicture = next?.backdrop,
        canUndo = canUndo,
        liked = liked,
        onSave = viewModel.deck::save,
        onSkip = viewModel.deck::skip,
        onSeen = viewModel.deck::seen,
        onUndo = viewModel.deck::undo,
        onRetry = viewModel.deck::retry,
        onDetails = { card?.shown?.pick?.let { onOpenTitle("tmdb:${it.tmdbId}", if (it.tv) "series" else "movie") } }
    )
}

@Composable
internal fun OneAtATimePage(
    card: OneAtATimeCard?,
    stage: DiscoverDeck.Stage,
    nextPicture: String?,
    canUndo: Boolean,
    liked: Set<String>,
    onSave: () -> Unit,
    onSkip: () -> Unit,
    onSeen: () -> Unit,
    onUndo: () -> Unit,
    onRetry: () -> Unit,
    onDetails: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(nextPicture) {
        val url = nextPicture ?: return@LaunchedEffect
        // The size the page shows it at, or the picture made ready would be made a second time.
        val screen = context.resources.displayMetrics
        context.imageLoader.execute(
            ImageRequest.Builder(context)
                .data(sizedHomeArtworkUrl(url, SCOUT_BACKDROP_WIDTH))
                .size(screen.widthPixels, screen.heightPixels)
                .build()
        )
    }
    val answers = remember { FocusRequester() }
    val alone = remember { FocusRequester() }
    val showing = stage == DiscoverDeck.Stage.SHOWING && card != null
    val hasButtons = showing || (stage != DiscoverDeck.Stage.LOADING && (canUndo || stage == DiscoverDeck.Stage.UNREACHABLE))
    LaunchedEffect(showing, hasButtons, stage) {
        if (hasButtons) (if (showing) answers else alone).requestFocusAfterFrames()
    }

    Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
        ScoutBackdrop(card?.shown?.pick?.backdrop)
        Box(
            Modifier
                .sidebarPageContent()
                .fillMaxSize()
                .padding(horizontal = NuvioTheme.spacing.screen.overscanHorizontal, vertical = NuvioTheme.spacing.screen.overscanVertical)
        ) {
            Text(
                stringResource(R.string.scout_one_title),
                style = MaterialTheme.typography.headlineMedium,
                color = NuvioTheme.colors.TextPrimary
            )
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
                when {
                    showing && card != null -> {
                        OneAtATimeWords(card, liked)
                        Spacer(Modifier.height(NuvioTheme.spacing.lg))
                        Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                            Answer(R.string.scout_one_save, Icons.Default.Add, onSave, Modifier.focusRequester(answers))
                            Answer(R.string.scout_one_skip, Icons.Default.Close, onSkip)
                            Answer(R.string.scout_one_seen, Icons.Default.Check, onSeen)
                            Answer(R.string.scout_details, Icons.Outlined.Info, onDetails)
                            Answer(R.string.scout_one_undo, Icons.AutoMirrored.Filled.Undo, onUndo, enabled = canUndo)
                        }
                    }
                    stage == DiscoverDeck.Stage.UNREACHABLE -> {
                        Sentence(scoutNoTitles())
                        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                            ScoutChip(stringResource(R.string.action_retry), onRetry, Modifier.focusRequester(alone))
                            if (canUndo) Answer(R.string.scout_one_undo, Icons.AutoMirrored.Filled.Undo, onUndo)
                        }
                    }
                    stage == DiscoverDeck.Stage.EMPTY -> {
                        Sentence(R.string.scout_one_empty, R.string.scout_one_empty_sub)
                        if (canUndo) Answer(R.string.scout_one_undo, Icons.AutoMirrored.Filled.Undo, onUndo, Modifier.focusRequester(alone))
                    }
                }
            }
        }
    }
}

@Composable
private fun OneAtATimeWords(card: OneAtATimeCard, liked: Set<String>) {
    val pick = card.shown.pick
    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        ScoutHeroLogo(card.logo, pick.name, 80.dp)
        Text(
            scoutReasonLine(card.shown, liked),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = NuvioTheme.colors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        pick.overview?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = it.contentTextDirection()),
                color = NuvioTheme.colors.TextPrimary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(.5f)
            )
        }
        Text(scoutMetaLine(card.shown), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = 1)
    }
}

@Composable
private fun Answer(label: Int, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    ScoutChip(stringResource(label), onClick, modifier, enabled = enabled, icon = { Icon(icon, null, Modifier.size(18.dp)) })
}

@Composable
private fun Sentence(title: Int, more: Int? = null) {
    Text(stringResource(title), style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary)
    more?.let {
        Spacer(Modifier.height(NuvioTheme.spacing.xxs))
        Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
    }
    Spacer(Modifier.height(NuvioTheme.spacing.lg))
}
