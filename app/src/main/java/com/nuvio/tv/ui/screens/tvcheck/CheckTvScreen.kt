package com.nuvio.tv.ui.screens.tvcheck

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.formatcheck.FormatCheckRunState
import com.nuvio.tv.core.formatcheck.FormatCheckSession
import com.nuvio.tv.core.formatcheck.FormatSuggestion
import com.nuvio.tv.core.tvcheck.TvCheckNote
import com.nuvio.tv.core.tvcheck.TvCheckState
import com.nuvio.tv.core.tvcheck.TvCheckStep
import com.nuvio.tv.core.tvcheck.TvSuggestion
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.screens.settings.suggestionName
import com.nuvio.tv.ui.streamchoice.ReasonText
import com.nuvio.tv.ui.streamchoice.TvFactLine
import com.nuvio.tv.ui.streamchoice.TvFactsText
import com.nuvio.tv.ui.theme.NuvioTheme

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Composable
fun CheckTvScreen(viewModel: CheckTvViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val facts by viewModel.facts.collectAsState()
    val probe by viewModel.probe.collectAsState()
    val canUndo by viewModel.canUndo.collectAsState()
    val outcome by viewModel.outcome.collectAsState()
    val clips by FormatCheckSession.state.collectAsState()

    Box(modifier = Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
        // Between clips this page shows for a moment behind the run's own panel.
        if (clips is FormatCheckRunState.Preparing || clips is FormatCheckRunState.Playing) return@Box
        CheckTvContent(
            state = state,
            lines = TvFactsText.lines(context.resources, facts, probe?.routeKey),
            canUndo = canUndo,
            outcome = outcome,
            onStart = { viewModel.start(context.activity()) },
            onStop = viewModel::stop,
            onApply = viewModel::apply,
            onUndo = viewModel::undo,
            onEachFormat = { FormatCheckSession.requestOpen() }
        )
    }
}

@Composable
internal fun CheckTvContent(
    state: TvCheckState,
    lines: List<TvFactLine>,
    canUndo: Boolean,
    outcome: ApplyOutcome?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onApply: (List<TvSuggestion>) -> Unit,
    onUndo: () -> Unit,
    onEachFormat: () -> Unit
) {
    val running = state.step == TvCheckStep.FORMATS || state.step == TvCheckStep.SPEED || state.step == TvCheckStep.TUNING
    BackHandler(enabled = running, onBack = onStop)
    var leftOut by remember(state.suggestions) { mutableStateOf(emptySet<TvSuggestion>()) }
    val applied = outcome == ApplyOutcome.APPLIED
    val open = state.step == TvCheckStep.READY && state.suggestions.isNotEmpty() && outcome == null
    val main = remember { FocusRequester() }
    // Each part of the check puts another first button on the page; the remote follows it.
    LaunchedEffect(running, open, applied) {
        withFrameNanos { }
        runCatching { main.requestFocus() }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 32.dp)
    ) {
        item(key = "title") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.check_tv_title), style = MaterialTheme.typography.headlineMedium, color = NuvioTheme.colors.TextPrimary)
                Line(stringResource(stepText(state.step) ?: R.string.check_tv_intro))
                state.notes.forEach { Line(stringResource(noteText(it))) }
                outcome?.let { Line(stringResource(outcomeText(it))) }
            }
        }
        if (running) {
            item(key = "stop") {
                SettingsGroupCard {
                    SettingsActionRow(stringResource(R.string.check_tv_stop), null, onClick = onStop, modifier = Modifier.focusRequester(main))
                }
            }
            return@LazyColumn
        }
        if (state.step == TvCheckStep.READY) {
            item(key = "found") {
                SettingsGroupCard(title = stringResource(R.string.check_tv_found)) {
                    lines.forEach { line ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                        ) {
                            Text(line.label, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary, modifier = Modifier.width(150.dp))
                            Text(line.value, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            if (state.suggestions.isEmpty()) item(key = "fine") { Line(stringResource(R.string.check_tv_nothing_to_change)) }
        }
        if (open) {
            item(key = "suggestions") {
                SettingsGroupCard(title = stringResource(R.string.check_tv_suggestions)) {
                    state.suggestions.forEach { suggestion ->
                        SettingsToggleRow(
                            title = suggestionTitle(suggestion),
                            subtitle = suggestionWhy(suggestion),
                            checked = suggestion !in leftOut,
                            onToggle = { leftOut = if (suggestion in leftOut) leftOut - suggestion else leftOut + suggestion }
                        )
                    }
                }
            }
            item(key = "apply") {
                SettingsGroupCard {
                    SettingsActionRow(
                        title = stringResource(R.string.check_tv_apply),
                        subtitle = null,
                        onClick = { (state.suggestions - leftOut).takeIf { it.isNotEmpty() }?.let(onApply) },
                        modifier = Modifier.focusRequester(main)
                    )
                }
            }
        }
        item(key = "actions") {
            SettingsGroupCard {
                SettingsActionRow(
                    title = stringResource(if (state.step == TvCheckStep.READY) R.string.check_tv_start_again else R.string.check_tv_start),
                    subtitle = null,
                    onClick = onStart,
                    modifier = if (open) Modifier else Modifier.focusRequester(main)
                )
                if (canUndo) SettingsActionRow(stringResource(R.string.check_tv_undo), stringResource(R.string.check_tv_undo_sub), onClick = onUndo)
                SettingsActionRow(stringResource(R.string.check_tv_each_format), null, onClick = onEachFormat)
            }
        }
    }
}

@Composable
private fun Line(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)

private fun stepText(step: TvCheckStep): Int? = when (step) {
    TvCheckStep.FORMATS -> R.string.check_tv_step_formats
    TvCheckStep.SPEED -> R.string.check_tv_step_speed
    TvCheckStep.TUNING -> R.string.check_tv_step_tuning
    TvCheckStep.NOT_STARTED, TvCheckStep.READY -> null
}

internal fun noteText(note: TvCheckNote): Int = when (note) {
    TvCheckNote.STOPPED -> R.string.check_tv_note_stopped
    TvCheckNote.FORMATS_FAILED -> R.string.check_tv_note_formats_failed
    TvCheckNote.NO_INTERNET -> R.string.check_tv_note_no_internet
    TvCheckNote.NOTHING_PLAYED -> R.string.check_tv_note_nothing_played
    TvCheckNote.TUNING_FAILED -> R.string.check_tv_note_tuning_failed
}

private fun outcomeText(outcome: ApplyOutcome): Int = when (outcome) {
    ApplyOutcome.APPLIED -> R.string.check_tv_applied
    ApplyOutcome.UNDONE -> R.string.check_tv_undone
    ApplyOutcome.SETTINGS_CHANGED -> R.string.check_tv_settings_changed
}

@Composable
private fun suggestionTitle(suggestion: TvSuggestion): String = when (suggestion) {
    is TvSuggestion.Style -> stringResource(R.string.check_tv_suggest_style, stringResource(ReasonText.styleNameRes(suggestion.style)))
    is TvSuggestion.MarkFormat -> stringResource(R.string.check_tv_suggest_mark, suggestionName(FormatSuggestion.Streams(suggestion.family)))
    is TvSuggestion.DecodeSound -> stringResource(R.string.check_tv_suggest_sound, suggestionName(FormatSuggestion.AudioDecode(suggestion.route)))
    is TvSuggestion.Tune -> stringResource(R.string.check_tv_suggest_tune)
}

@Composable
private fun suggestionWhy(suggestion: TvSuggestion): String? = when (suggestion) {
    is TvSuggestion.Style -> stringResource(ReasonText.styleDescriptionRes(suggestion.style))
    is TvSuggestion.MarkFormat -> stringResource(R.string.check_tv_suggest_mark_why)
    is TvSuggestion.DecodeSound -> stringResource(R.string.check_tv_suggest_sound_why)
    is TvSuggestion.Tune -> suggestion.plan.names.takeIf { it.isNotEmpty() }
        ?.let { stringResource(R.string.check_tv_suggest_tune_why, it.joinToString(", ")) }
}
