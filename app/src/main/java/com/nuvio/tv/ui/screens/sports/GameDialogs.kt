package com.nuvio.tv.ui.screens.sports

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.sports.Competition
import com.nuvio.tv.core.sports.Competitions
import com.nuvio.tv.core.sports.ScheduledGame
import com.nuvio.tv.core.sports.ScoreChoices
import com.nuvio.tv.core.sports.SportsEvent
import com.nuvio.tv.core.sports.SportsTeam
import com.nuvio.tv.core.sports.TableGroup
import com.nuvio.tv.core.sports.TableRow
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.v2.components.NuvioActionPill

/** What can be done with a channel or a game that only a link knows. */
@Composable
internal fun EventDialog(title: String, onWatch: () -> Unit, onPair: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    NuvioDialog(onDismiss = onDismiss, title = title) {
        Pill(stringResource(R.string.sports_watch), onWatch, Modifier.focusRequester(first))
        Pill(stringResource(R.string.sports_two_pick), onPair)
    }
}

@Composable
internal fun GameDialog(
    game: ScheduledGame,
    event: SportsEvent?,
    choices: ScoreChoices,
    onWatch: () -> Unit,
    onPair: (() -> Unit)?,
    onFollow: (SportsTeam, Boolean) -> Unit,
    onTable: () -> Unit,
    onDismiss: () -> Unit
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.sports_game_title, game.away.name, game.home.name),
        subtitle = if (event == null) stringResource(R.string.sports_no_link) else gameLine(game, choices)
    ) {
        if (event != null) Pill(stringResource(R.string.sports_watch), onWatch, Modifier.focusRequester(first))
        if (onPair != null) Pill(stringResource(R.string.sports_two_pick), onPair)
        listOf(game.away, game.home).forEachIndexed { at, team ->
            val followed = team.key in choices.teams
            Pill(
                stringResource(if (followed) R.string.sports_unfollow else R.string.sports_follow, team.name), { onFollow(team, !followed) },
                if (event == null && at == 0) Modifier.focusRequester(first) else Modifier
            )
        }
        Pill(stringResource(R.string.sports_table), onTable)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScoresDialog(state: SportsUiState, actions: SportsActions, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    NuvioDialog(
        onDismiss = onDismiss, title = stringResource(R.string.sports_scores), width = 720.dp,
        subtitle = stringResource(if (state.hasGamesKey) R.string.sports_scores_body else R.string.sports_scores_no_key)
    ) {
        if (!state.hasGamesKey) {
            Pill(stringResource(R.string.sports_add_key), { onDismiss(); actions.onAddLink() }, Modifier.focusRequester(first))
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                Competitions.ALL.forEachIndexed { at, competition ->
                    val shown = competition.id in state.choices.competitions
                    Chosen(competition.name, shown, if (at == 0) Modifier.focusRequester(first) else Modifier) { actions.onShowLeague(competition, !shown) }
                }
            }
            Chosen(stringResource(R.string.sports_hide_scores), state.choices.hideScores) { actions.onHideScores(!state.choices.hideScores) }
        }
    }
}

@Composable
private fun Chosen(label: String, chosen: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    NuvioActionPill(onClick, modifier, selected = chosen) { Text(if (chosen) "\u2713 $label" else label, style = MaterialTheme.typography.labelLarge, maxLines = 1) }

private class Loaded(val groups: List<TableGroup>?)

@Composable
internal fun TablesDialog(competitions: List<Competition>, onPick: (Competition) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.sports_tables)) {
        competitions.forEachIndexed { at, competition ->
            Pill(competition.name, { onPick(competition) }, if (at == 0) Modifier.focusRequester(first) else Modifier)
        }
    }
}

@Composable
internal fun TableDialog(competition: Competition, load: suspend (Competition) -> List<TableGroup>?, onDismiss: () -> Unit) {
    val table by produceState<Loaded?>(null, competition) { value = Loaded(load(competition)) }
    NuvioDialog(onDismiss = onDismiss, title = competition.name, width = 640.dp) {
        val loaded = table
        val groups = loaded?.groups
        when {
            loaded == null -> LoadingIndicator()
            groups.isNullOrEmpty() -> Text(stringResource(R.string.sports_no_table), color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodyLarge)
            else -> {
                val first = remember { FocusRequester() }
                LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
                val lines = remember(groups) { groups.flatMap { group -> listOf(group to null) + group.rows.map { group to it } } }
                LazyColumn(Modifier.height(360.dp)) {
                    itemsIndexed(lines) { at, (group, row) ->
                        if (row == null) Text(
                            group.name, Modifier.padding(top = NuvioTheme.spacing.md, bottom = NuvioTheme.spacing.xs),
                            color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.titleSmall
                        ) else TableLine(row, if (at == 1) Modifier.focusRequester(first) else Modifier)
                    }
                }
            }
        }
    }
}

/** Takes focus only so that the remote can move through a long table. */
@Composable
private fun TableLine(row: TableRow, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val color = if (focused) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextPrimary
    Row(modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.focusable().padding(vertical = NuvioTheme.spacing.xs)) {
        Text("${row.position}", Modifier.width(36.dp), color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodyLarge)
        Text(row.team, Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(row.record.orEmpty(), Modifier.width(110.dp), color = color, style = MaterialTheme.typography.bodyLarge)
        Text(row.points.orEmpty(), Modifier.width(44.dp), color = color, style = MaterialTheme.typography.bodyLarge)
    }
}
