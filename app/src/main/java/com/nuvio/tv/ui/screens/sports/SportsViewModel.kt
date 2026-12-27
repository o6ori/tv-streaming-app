package com.nuvio.tv.ui.screens.sports

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.sports.Competition
import com.nuvio.tv.core.sports.Competitions
import com.nuvio.tv.core.sports.GamePhase
import com.nuvio.tv.core.sports.LiveRequest
import com.nuvio.tv.core.sports.LiveRequests
import com.nuvio.tv.core.sports.ScheduleProblem
import com.nuvio.tv.core.sports.ScheduledGame
import com.nuvio.tv.core.sports.ScoreChoices
import com.nuvio.tv.core.sports.ScoreSettings
import com.nuvio.tv.core.sports.SportsAnswer
import com.nuvio.tv.core.sports.SportsEvent
import com.nuvio.tv.core.sports.SportsLink
import com.nuvio.tv.core.sports.SportsLinks
import com.nuvio.tv.core.sports.SportsReader
import com.nuvio.tv.core.sports.SportsRow
import com.nuvio.tv.core.sports.SportsSchedule
import com.nuvio.tv.core.sports.SportsTeam
import com.nuvio.tv.core.sports.TableGroup
import com.nuvio.tv.core.sports.matchGame
import com.nuvio.tv.core.sports.sportsRows
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SportsUiState(
    val rows: List<SportsRow> = emptyList(),
    val games: List<GamesRow> = emptyList(),
    val choices: ScoreChoices = ScoreChoices(),
    val hasGamesKey: Boolean = false,
    val gamesProblem: ScheduleProblem? = null,
    val links: List<SportsLink> = emptyList(),
    /** Names of links that still have to answer, that could not be reached and that had nothing. */
    val waiting: List<String> = emptyList(),
    val unreachable: List<String> = emptyList(),
    val nothing: List<String> = emptyList(),
    /** Names of lists of which only the first part is shown. */
    val cut: List<String> = emptyList(),
    val opening: String? = null,
    val notPlaying: String? = null,
    /** Picked to be watched with a second game, which the next press picks. */
    val pairing: SportsEvent? = null
)

/** A game of the schedule, and what of the owner's links shows it. */
data class GameCard(val game: ScheduledGame, val event: SportsEvent?)
data class GamesRow(val competition: Competition, val games: List<GameCard>)

/** A league's games: followed teams first, then what is on, what is coming and what is over. */
internal fun gamesRows(games: List<ScheduledGame>, events: List<SportsEvent>, choices: ScoreChoices, now: Long): List<GamesRow> {
    val linked = HashMap<String, SportsEvent>()
    events.forEach { event -> matchGame(event, games, now)?.let { linked.putIfAbsent(it.id, event) } }
    return games.groupBy { it.competition }.entries.mapNotNull { (id, played) -> Competitions.of(id)?.let { it to played } }
        .sortedBy { (competition, _) -> choices.competitions.indexOf(competition.id) }
        .map { (competition, played) ->
            GamesRow(competition, played.sortedWith(
                compareBy({ !choices.follows(it) }, { if (it.phase == GamePhase.ON) 0 else if (it.phase == GamePhase.COMING) 1 else 2 }, { it.startsAt }, { it.id })
            ).map { GameCard(it, linked[it.id]) })
        }
}

data class SportsPlay(val request: LiveRequest, val artwork: String?, val second: LiveRequest? = null)

@HiltViewModel
class SportsViewModel @Inject constructor(
    private val links: SportsLinks,
    private val reader: SportsReader,
    private val schedule: SportsSchedule,
    private val scores: ScoreSettings
) : ViewModel() {
    private val _state = MutableStateFlow(SportsUiState())
    val state: StateFlow<SportsUiState> = _state.asStateFlow()
    private val _play = MutableStateFlow<SportsPlay?>(null)
    val play: StateFlow<SportsPlay?> = _play.asStateFlow()

    /** The card to come back to. */
    var lastFocused: String? = null

    private val answers = LinkedHashMap<SportsLink, SportsAnswer?>()
    private val reading = HashMap<SportsLink, Job>()
    private var readAt = 0L
    private var opening: Job? = null
    private var watching: Job? = null
    private val showing = Mutex()

    init {
        viewModelScope.launch {
            links.all.collect { now ->
                (answers.keys - now.toSet()).toList().forEach { gone ->
                    answers.remove(gone)
                    reading.remove(gone)?.cancel()
                }
                now.filter { it !in answers }.forEach(::read)
                show()
            }
        }
        viewModelScope.launch { merge(schedule.state.drop(1), scores.choices.drop(1), scores.hasKey.drop(1)).collect { show() } }
    }

    /** The page is in front: what is on may have changed since it was last read. */
    fun shown(nowMs: Long = SystemClock.elapsedRealtime()) {
        if (nowMs - readAt >= STALE_MS) refresh(nowMs) else viewModelScope.launch { show() }
        if (watching?.isActive != true) watching = viewModelScope.launch {
            while (true) {
                askForGames()
                delay(GAMES_EVERY_MS)
                schedule.live(leagueOnScreen())
                show()
            }
        }
    }

    /** Something else is in front: no request for a score that nobody sees. */
    fun hidden() {
        watching?.cancel()
        watching = null
    }

    private suspend fun askForGames() {
        if (scores.hasKey.value) schedule.refresh(leagueOnScreen())
    }

    private fun leagueOnScreen(): String? {
        val game = lastFocused?.removePrefix(FEATURED)
        return _state.value.games.firstOrNull { row -> row.games.any { it.game.id == game } }?.competition?.id
    }

    suspend fun table(competition: Competition): List<TableGroup>? = schedule.table(competition)

    fun follow(team: SportsTeam, followed: Boolean) = scores.setFollowed(team, followed)

    fun showLeague(competition: Competition, shown: Boolean) {
        val now = scores.choices.value.competitions
        scores.setCompetitions(if (shown) now + competition.id else now - competition.id)
        viewModelScope.launch { askForGames() }
    }

    fun hideScores(hide: Boolean) = scores.setHideScores(hide)

    fun refresh(nowMs: Long = SystemClock.elapsedRealtime()) {
        readAt = nowMs
        links.all.value.forEach(::read)
        viewModelScope.launch { show() }
    }

    /** Each link by itself, so that a slow or broken one holds nothing up. What it said before stays until it answers. */
    private fun read(link: SportsLink) {
        if (reading[link]?.isActive == true) return
        if (readAt == 0L) readAt = SystemClock.elapsedRealtime()
        answers.putIfAbsent(link, null)
        reading[link] = viewModelScope.launch {
            val answer = reader.read(link)
            val before = answers[link]
            answers[link] = if (answer == SportsAnswer.Unreachable && before is SportsAnswer.Found) before else answer
            reading.remove(link)
            show()
        }
    }

    fun open(event: SportsEvent) {
        opening?.cancel()
        _state.update { it.copy(opening = event.id, notPlaying = null) }
        opening = viewModelScope.launch {
            val first = _state.value.pairing?.takeIf { it.id != event.id }
            val (request, firstRequest) = coroutineScope {
                val one = first?.let { async { reader.open(it) } }
                reader.open(event) to one?.await()
            }
            val missing = if (request == null) event else first.takeIf { firstRequest == null }
            if (request != null && missing == null) {
                if (firstRequest == null) LiveRequests.open(request) else LiveRequests.openTwo(firstRequest, request)
                _play.value = if (firstRequest == null) SportsPlay(request, event.artwork) else SportsPlay(firstRequest, first?.artwork, request)
            }
            _state.update { it.copy(opening = null, notPlaying = missing?.title, pairing = it.pairing.takeIf { missing != null }) }
        }
    }

    /** [event] waits for a second game to be watched with, or no longer does. */
    fun pairWith(event: SportsEvent?) = _state.update { it.copy(pairing = event, notPlaying = null) }

    fun played() {
        _play.value = null
    }

    fun remove(link: SportsLink) {
        viewModelScope.launch { links.remove(link) }
    }

    /** One at a time: an older look that takes longer must not put back what has changed since. */
    private suspend fun show() = showing.withLock {
        val now = answers.toMap()
        val events = now.values.filterIsInstance<SportsAnswer.Found>().flatMap { it.events }
        val time = System.currentTimeMillis()
        val choices = scores.choices.value
        val games = schedule.state.value
        val (rows, played) = withContext(Dispatchers.Default) { sportsRows(events, time) to gamesRows(games.games, events, choices, time) }
        fun named(which: (SportsAnswer?) -> Boolean) = now.filterValues(which).keys.map { it.name }
        _state.update {
            it.copy(
                rows = rows,
                games = played,
                choices = choices,
                hasGamesKey = scores.hasKey.value,
                gamesProblem = games.problem.takeIf { scores.hasKey.value },
                links = links.all.value,
                waiting = named { answer -> answer == null },
                unreachable = named { answer -> answer == SportsAnswer.Unreachable },
                nothing = named { answer -> answer == SportsAnswer.Nothing },
                cut = named { answer -> answer is SportsAnswer.Found && answer.more }
            )
        }
    }

    private companion object {
        const val STALE_MS = 5 * 60_000L
        const val GAMES_EVERY_MS = 60_000L
    }
}
