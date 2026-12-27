@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.scout

import com.nuvio.tv.ui.screens.player.SilentTest
import com.nuvio.tv.core.tmdb.TmdbKey
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.scout.ScoutAiState
import com.nuvio.tv.core.scout.ScoutAiStore
import com.nuvio.tv.core.scout.ScoutEngine
import com.nuvio.tv.core.scout.ScoutPicksAi
import com.nuvio.tv.core.scout.ask.AskDoor
import com.nuvio.tv.core.scout.ask.AskNeedsOk
import com.nuvio.tv.core.scout.ask.AskSummaryOutcome
import com.nuvio.tv.core.scout.scoutSignals
import com.nuvio.tv.core.scout.toPick
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.data.local.ScoutStore
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.ScoutPick
import com.nuvio.tv.domain.model.ScoutRating
import com.nuvio.tv.domain.model.ScoutTitle
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.ui.components.GridContentCard
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.scout.ask.AskButton
import com.nuvio.tv.ui.screens.scout.ask.AskConsentDialog
import com.nuvio.tv.ui.screens.scout.ask.Panel
import com.nuvio.tv.ui.screens.scout.ask.QuestionField
import com.nuvio.tv.ui.screens.scout.ask.failureText
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

const val SCOUT_QUICK_START_COUNT = 5
private const val MIN_TITLES_TO_GO_ON = 3
private const val QUICK_MIN_VOTES = 3000

data class ScoutQuickState(val loading: Boolean = true, val picks: List<ScoutPick> = emptyList(), val chosen: Set<String> = emptySet())

@HiltViewModel
class ScoutQuickStartViewModel @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val store: ScoutStore,
    private val engine: ScoutEngine,
    private val aiStore: ScoutAiStore,
    private val watchProgress: dagger.Lazy<WatchProgressRepository>
) : ViewModel() {
    val state = MutableStateFlow(ScoutQuickState())

    /** Only once, and only for a profile with too little to go on; never to a test on the box, which would use it up. */
    suspend fun shouldOffer(): Boolean {
        if (aiStore.read().quickStartOffered || TmdbKey.value.isBlank() || SilentTest.on) return false
        val signals = scoutSignals(
            watchProgress.get().tasteHistory.first(), watchProgress.get().allProgress.first(),
            store.current().ratings.values, System.currentTimeMillis()
        )
        return signals.count { it.weight > 0 } < MIN_TITLES_TO_GO_ON
    }

    fun load() {
        viewModelScope.launch {
            val key = TmdbKey.value
            val films = runCatching { tmdbApi.discoverMovies(apiKey = key, sortBy = "popularity.desc", voteCountGte = QUICK_MIN_VOTES) }
                .getOrNull()?.body()?.results.orEmpty().mapNotNull { it.toPick(false) }
            val series = runCatching { tmdbApi.discoverTv(apiKey = key, sortBy = "popularity.desc", voteCountGte = QUICK_MIN_VOTES, withoutGenres = "10763,10764,10766,10767") }
                .getOrNull()?.body()?.results.orEmpty().mapNotNull { it.toPick(true) }
            val mixed = (0 until maxOf(films.size, series.size)).flatMap { listOfNotNull(films.getOrNull(it), series.getOrNull(it)) }
            // Without titles to choose from it was not really offered.
            if (mixed.isNotEmpty()) aiStore.update { it.copy(quickStartOffered = true) }
            state.update { it.copy(loading = false, picks = mixed) }
        }
    }

    fun toggle(pick: ScoutPick) = state.update { old ->
        val chosen = if (pick.key in old.chosen) old.chosen - pick.key
        else if (old.chosen.size < SCOUT_QUICK_START_COUNT) old.chosen + pick.key else old.chosen
        old.copy(chosen = chosen)
    }

    fun finish(onDone: () -> Unit) {
        val now = state.value
        viewModelScope.launch {
            now.picks.filter { it.key in now.chosen }.forEach { pick ->
                store.setRating(
                    ScoutTitle("tmdb:${pick.tmdbId}", if (pick.tv) "series" else "movie", pick.name, pick.poster),
                    ScoutRating.LOVE
                )
            }
            if (now.chosen.isNotEmpty()) {
                engine.reset()
                engine.refreshIfDue()
            }
        }
        onDone()
    }
}

private fun ScoutPick.toCard() = MetaPreview(
    id = "tmdb:$tmdbId",
    type = if (tv) ContentType.SERIES else ContentType.MOVIE,
    rawType = if (tv) "series" else "movie",
    name = name,
    poster = poster,
    posterShape = PosterShape.POSTER,
    background = backdrop,
    logo = null,
    description = overview,
    releaseInfo = released?.take(4),
    released = released,
    imdbRating = rating,
    voteCount = votes,
    genres = emptyList()
)

@Composable
fun ScoutQuickStartGate(onOffer: () -> Unit, viewModel: ScoutQuickStartViewModel = hiltViewModel()) {
    LaunchedEffect(Unit) { if (viewModel.shouldOffer()) onOffer() }
}

@Composable
fun ScoutQuickStartScreen(onDone: () -> Unit, viewModel: ScoutQuickStartViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { viewModel.load() }
    val skip = remember { FocusRequester() }
    LaunchedEffect(state.loading) { if (!state.loading) (if (state.picks.isEmpty()) skip else first).requestFocusAfterFrames() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .padding(horizontal = NuvioTheme.spacing.screen.overscanHorizontal, vertical = NuvioTheme.spacing.screen.overscanVertical),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        ScoutPageTitle(stringResource(R.string.scout_picks_quick_title), inset = 0.dp) {
            Text(
                stringResource(R.string.scout_picks_quick_count, state.chosen.size, SCOUT_QUICK_START_COUNT),
                style = MaterialTheme.typography.bodyLarge,
                color = NuvioTheme.colors.TextSecondary
            )
            AskButton(stringResource(R.string.scout_picks_quick_skip), onDone, Modifier.focusRequester(skip))
            AskButton(stringResource(R.string.scout_picks_quick_done), { viewModel.finish(onDone) }, primary = true, enabled = state.chosen.isNotEmpty())
        }
        Text(stringResource(R.string.scout_picks_quick_sub), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
        if (!state.loading && state.picks.isEmpty()) {
            Text(stringResource(scoutNoTitles()), style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary)
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(NuvioTheme.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            items(state.picks, key = { it.key }) { pick ->
                Box {
                    GridContentCard(
                        item = pick.toCard(),
                        focusRequester = if (pick == state.picks.first()) first else null,
                        showReleaseInfo = true,
                        onFocused = {},
                        onClick = { viewModel.toggle(pick) }
                    )
                    if (pick.key in state.chosen) {
                        Box(
                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(32.dp)
                                .background(NuvioTheme.colors.Secondary, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = NuvioTheme.colors.OnSecondary)
                        }
                    }
                }
            }
        }
    }
}

data class ScoutWordsState(val ai: ScoutAiState = ScoutAiState(), val working: Boolean = false, val failure: String? = null, val hasKey: Boolean = false, val needsOk: AskNeedsOk? = null)

@HiltViewModel
class ScoutWordsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val aiStore: ScoutAiStore,
    private val ai: ScoutPicksAi,
    private val engine: ScoutEngine,
    private val door: AskDoor
) : ViewModel() {
    private var afterOk: () -> Unit = {}
    val state = MutableStateFlow(ScoutWordsState(aiStore.read()))

    init {
        viewModelScope.launch {
            val hasKey = withContext(Dispatchers.IO) { runCatching { door.config() != null }.getOrDefault(false) }
            state.update { it.copy(hasKey = hasKey) }
        }
    }

    fun write() {
        if (state.value.working) return
        state.update { it.copy(working = true, failure = null) }
        viewModelScope.launch {
            val outcome = ai.writeSummary()
            if (outcome is AskSummaryOutcome.NeedsOk) return@launch ask(outcome.ask, ::write)
            val failure = (outcome as? AskSummaryOutcome.Failed)?.failure
            state.update { it.copy(working = false, ai = aiStore.read(), failure = failure?.let { f -> context.withAppLocale().getString(failureText(f)) }) }
        }
    }

    private fun ask(first: AskNeedsOk, then: () -> Unit) {
        afterOk = then
        state.update { it.copy(working = false, needsOk = first) }
    }

    fun answerOk(ok: Boolean) {
        val asked = state.value.needsOk ?: return
        state.update { it.copy(needsOk = null) }
        if (!ok) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { door.agree(asked.provider) }
            afterOk()
        }
    }

    fun save(text: String) {
        val saved = aiStore.update { it.copy(summary = text.trim().ifBlank { null }) }
        state.update { it.copy(ai = saved) }
    }

    fun remove() = save("")

    fun setSort(on: Boolean) {
        viewModelScope.launch {
            val first = if (on) ai.sortNeedsOk(engine.pool.value?.picked.orEmpty()) else null
            if (first != null) ask(first) { setSort(true) } else sort(on)
        }
    }

    private fun sort(on: Boolean) {
        val saved = aiStore.update { if (on) it.copy(sortOn = true) else it.copy(sortOn = false, sortedAt = 0L, sorted = emptyList()) }
        state.update { it.copy(ai = saved) }
        viewModelScope.launch {
            engine.reset()
            engine.refreshIfDue()
        }
    }
}

@Composable
fun ScoutWordsScreen(viewModel: ScoutWordsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<String?>(null) }
    val firstButton = remember { FocusRequester() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .padding(horizontal = NuvioTheme.spacing.screen.overscanHorizontal, vertical = NuvioTheme.spacing.screen.overscanVertical),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        ScoutPageTitle(stringResource(R.string.scout_picks_words_title), inset = 0.dp)
        Panel(Modifier.fillMaxWidth()) {
            val text = editing
            if (text != null) {
                QuestionField(value = text, onValueChange = { editing = it }, onSubmit = {
                    viewModel.save(text)
                    editing = null
                })
            } else {
                Text(
                    state.ai.summary ?: stringResource(R.string.scout_picks_words_empty),
                    style = MaterialTheme.typography.titleLarge,
                    color = if (state.ai.summary == null) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextPrimary
                )
            }
            Text(
                state.failure ?: stringResource(R.string.scout_picks_words_sub),
                style = MaterialTheme.typography.bodyMedium,
                color = NuvioTheme.colors.TextSecondary,
                modifier = Modifier.padding(vertical = NuvioTheme.spacing.md)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                if (editing != null) {
                    AskButton(stringResource(R.string.scout_picks_quick_done), {
                        editing?.let(viewModel::save)
                        editing = null
                    }, primary = true)
                } else {
                    AskButton(
                        stringResource(R.string.scout_picks_words_edit),
                        { editing = state.ai.summary.orEmpty() },
                        modifier = Modifier.focusRequester(firstButton)
                    )
                    AskButton(
                        stringResource(if (state.working) R.string.scout_picks_words_writing else R.string.scout_picks_words_write),
                        viewModel::write,
                        enabled = state.hasKey && !state.working
                    )
                    if (state.ai.summary != null) AskButton(stringResource(R.string.scout_picks_words_remove), viewModel::remove)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)) {
                Text(stringResource(R.string.scout_picks_sort_title), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
                Text(stringResource(R.string.scout_picks_sort_sub), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
            }
            AskButton(
                stringResource(if (state.ai.sortOn) R.string.scout_picks_on else R.string.scout_picks_off),
                { viewModel.setSort(!state.ai.sortOn) },
                primary = state.ai.sortOn,
                enabled = state.hasKey
            )
        }
        Text(stringResource(R.string.scout_picks_sent), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
    }
    state.needsOk?.let { AskConsentDialog(it, onAnswer = viewModel::answerOk) }
    LaunchedEffect(Unit) { runCatching { firstButton.requestFocus() } }
    androidx.activity.compose.BackHandler(enabled = editing != null) { editing = null }
}
