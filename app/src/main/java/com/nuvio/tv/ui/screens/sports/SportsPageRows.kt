package com.nuvio.tv.ui.screens.sports

import androidx.compose.runtime.Immutable
import com.nuvio.tv.core.sports.Competition
import com.nuvio.tv.core.sports.Competitions
import com.nuvio.tv.core.sports.GamePhase
import com.nuvio.tv.core.sports.ScheduledGame
import com.nuvio.tv.core.sports.SportsEvent
import com.nuvio.tv.core.sports.SportsRow
import com.nuvio.tv.core.sports.SportsTeam

/** What of the page is shown: everything, the followed teams, or one sport. */
internal sealed interface SportsFilter {
    data object All : SportsFilter
    data object Mine : SportsFilter
    data class Sport(val sport: String) : SportsFilter
}

internal sealed interface PageRowTitle {
    data object Live : PageRowTitle
    data object Soon : PageRowTitle
    data class Named(val name: String?) : PageRowTitle
}

/** One row of the page: what is on now, what a link offers, or the games of a league. */
@Immutable
internal class PageRow(val key: String, val title: PageRowTitle, val cards: List<PageCard>)

@Immutable
internal class PageCard(val id: String, val event: SportsEvent?, val game: ScheduledGame?, val live: Boolean = false)

/** The large card on top stands for a game that has its own card below, so it needs an id of its own. */
internal const val FEATURED = "featured:"
internal const val MOST_FEATURED = 8

private fun SportsFilter.shows(game: ScheduledGame, state: SportsUiState): Boolean = when (this) {
    SportsFilter.All -> true
    SportsFilter.Mine -> state.choices.follows(game)
    is SportsFilter.Sport -> Competitions.of(game.competition)?.sport == sport
}

private fun gameCard(card: GameCard) = PageCard(card.game.id, card.event, card.game, live = card.game.phase == GamePhase.ON)

/** What can be watched now stays on top, then the schedule, then the rest of the links. */
internal fun pageRows(state: SportsUiState, filter: SportsFilter = SportsFilter.All): List<PageRow> {
    val games = state.games.map { row -> row.competition to row.games.filter { filter.shows(it.game, state) } }
    val on = games.flatMap { it.second }.filter { it.game.phase == GamePhase.ON }.sortedBy { !state.choices.follows(it.game) }
    val taken = on.mapNotNullTo(HashSet()) { it.event?.id }
    // A link says nothing about sports and teams that could be relied on.
    val linked = if (filter == SportsFilter.All) state.rows else emptyList()
    val live = on.map(::gameCard) + linked.filterIsInstance<SportsRow.Live>().flatMap { it.events }.filter { it.id !in taken }
        .map { PageCard(it.id, it, null, live = true) }
    return buildList {
        if (live.isNotEmpty()) add(PageRow("live", PageRowTitle.Live, live))
        games.forEach { (competition, cards) ->
            val rest = cards.filter { it.game.phase != GamePhase.ON }
            if (rest.isNotEmpty()) add(PageRow("games:${competition.id}", PageRowTitle.Named(competition.name), rest.map(::gameCard)))
        }
        linked.forEach { row ->
            val cards = row.events.map { PageCard(it.id, it, null) }
            when (row) {
                is SportsRow.Live -> Unit
                is SportsRow.Soon -> add(PageRow("soon", PageRowTitle.Soon, cards))
                is SportsRow.Group -> add(PageRow("group:${row.name}", PageRowTitle.Named(row.name), cards))
            }
        }
    }
}

/** The games of the large card: what is on, then what comes next; followed teams first in both. */
internal fun featuredGames(state: SportsUiState, filter: SportsFilter = SportsFilter.All): List<PageCard> =
    state.games.flatMap { it.games }.filter { (it.game.phase == GamePhase.ON || it.game.phase == GamePhase.COMING) && filter.shows(it.game, state) }
        .sortedWith(compareBy({ it.game.phase != GamePhase.ON }, { !state.choices.follows(it.game) }, { it.game.startsAt }))
        .take(MOST_FEATURED).map(::gameCard)

/** The sports that have games now, in the order of the leagues. */
internal fun sportsShown(state: SportsUiState): List<String> = state.games.map { it.competition.sport }.distinct()

/** Soccer names the home team first, American sports the visitors. */
internal fun sides(game: ScheduledGame): List<Pair<SportsTeam, Int?>> {
    val both = listOf(game.away to game.score?.away, game.home to game.score?.home)
    return if (Competitions.of(game.competition)?.sport == Competition.SOCCER) both.reversed() else both
}
