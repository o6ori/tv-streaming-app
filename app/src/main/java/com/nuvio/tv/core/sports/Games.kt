package com.nuvio.tv.core.sports

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A league or cup whose games can be shown. [league] is the name the score service knows it by. */
data class Competition(
    val id: String,
    val name: String,
    /** The part of the score service it is in. */
    val sport: String,
    val league: String,
    /** The months it is played in; outside them nothing is asked. */
    val months: Set<Int>,
    /** Only for soccer, whose leagues have a number to look up: the country, or null for an international cup. */
    val country: String? = null,
    /** Words in a link's title or group that can only mean this kind of game. */
    val words: Set<String> = emptySet(),
    /** Its season is named after one year, not after the one it started in. */
    val withinOneYear: Boolean = false
) {
    val isSoccer: Boolean get() = sport == SOCCER

    /** Teams of all soccer leagues and cups share their numbers; elsewhere each league has its own. */
    val teamSpace: String get() = if (isSoccer) SOCCER else id

    companion object {
        const val SOCCER = "football"
    }
}

object Competitions {
    private val AUTUMN_TO_SPRING = setOf(8, 9, 10, 11, 12, 1, 2, 3, 4, 5, 6)
    private fun months(from: Int, to: Int) = generateSequence(from) { it % 12 + 1 }.takeWhile { it != to % 12 + 1 }.toSet()

    val NFL = Competition("nfl", "NFL", "american-football", "NFL", months(8, 2), words = setOf("nfl"))
    val NBA = Competition("nba", "NBA", "nba", "NBA", months(10, 6), words = setOf("nba"))
    val CFB = Competition("ncaaf", "College football", "american-football", "NCAA", months(8, 1), words = setOf("ncaaf", "cfb", "fbs", "college football"))
    val CBB = Competition("ncaab", "College basketball", "nba", "NCAA", months(11, 4), words = setOf("ncaab", "ncaam", "cbb", "college basketball"))
    val MLB = Competition("mlb", "MLB", "baseball", "MLB", months(2, 11), words = setOf("mlb"), withinOneYear = true)

    private fun soccer(id: String, name: String, country: String?, league: String = name, oneYear: Boolean = false, months: Set<Int> = AUTUMN_TO_SPRING) =
        Competition("soccer-$id", name, Competition.SOCCER, league, months, country, setOf("soccer", "futbol", "epl"), oneYear)

    val PREMIER_LEAGUE = soccer("premier-league", "Premier League", "England")
    val SOCCER = listOf(
        PREMIER_LEAGUE,
        soccer("champions-league", "UEFA Champions League", null),
        soccer("europa-league", "UEFA Europa League", null),
        soccer("la-liga", "La Liga", "Spain"),
        soccer("serie-a", "Serie A", "Italy"),
        soccer("bundesliga", "Bundesliga", "Germany"),
        soccer("ligue-1", "Ligue 1", "France"),
        soccer("mls", "Major League Soccer", "USA", oneYear = true, months = months(2, 12)),
        soccer("liga-mx", "Liga MX", "Mexico", months = months(7, 5)),
        soccer("world-cup", "World Cup", null, oneYear = true, months = setOf(6, 7))
    )

    /** Shown until the owner picks for themselves. Soccer waits for a pick, because nobody follows all of it. */
    val DEFAULT = listOf(NFL, NBA, CFB, CBB, MLB)
    val ALL = listOf(NFL, NBA, CFB, CBB) + SOCCER + MLB

    fun of(id: String): Competition? = ALL.firstOrNull { it.id == id }
}

/** [key] is the same wherever the team plays; [short] is "Bengals" where [name] is "Cincinnati Bengals". */
data class SportsTeam(val key: String, val name: String, val short: String, val abbreviation: String?, val logo: String? = null)

enum class GamePhase { COMING, ON, OVER, /** Postponed, called off, or a state nobody knows. */ OFF }

data class GameScore(val home: Int, val away: Int)

data class ScheduledGame(
    val id: String,
    val competition: String,
    val home: SportsTeam,
    val away: SportsTeam,
    val startsAt: Long,
    val phase: GamePhase,
    /** Null before the start and where the service gives none. */
    val score: GameScore?,
    /** Only soccer's clock counts up in a way that can be shown. */
    val minute: Int?,
    /** Which quarter, half or period is on, where the service says. */
    val period: Int? = null
) {
    /** Whether it may be played now, also when the last thing heard is from before its start. */
    fun mayBeOn(now: Long): Boolean = when (phase) {
        GamePhase.ON -> now < startsAt + LONGEST_GAME_MS
        GamePhase.COMING -> now in startsAt until startsAt + LONGEST_GAME_MS
        else -> false
    }

    private companion object {
        const val LONGEST_GAME_MS = 5 * 60 * 60_000L
    }
}

data class TableRow(val position: Int, val team: String, val record: String?, val points: String?)
data class TableGroup(val name: String, val rows: List<TableRow>)

fun dayOf(time: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
