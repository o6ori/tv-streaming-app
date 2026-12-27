package com.nuvio.tv.core.sports

import android.content.Context
import com.nuvio.tv.core.sports.Highlightly.Reply
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class ScheduleProblem { NO_KEY, REFUSED, USED_UP, UNREACHABLE }

data class ScheduleState(val games: List<ScheduledGame> = emptyList(), val problem: ScheduleProblem? = null)

/** The games of today and tomorrow in the leagues that are followed, and live scores, within what a free key allows. */
class SportsSchedule(
    private val context: Context,
    private val service: Highlightly,
    private val settings: ScoreSettings,
    private val zone: () -> ZoneId,
    private val now: () -> Long
) {
    private data class Day(val competition: String, val date: LocalDate)
    private data class Kept(val at: Long, val pages: Int, val games: List<ScheduledGame>)

    private val _state = MutableStateFlow(ScheduleState())
    val state: StateFlow<ScheduleState> = _state.asStateFlow()

    private val asking = Mutex()
    private var days: MutableMap<Day, Kept>? = null
    private val tables = HashMap<String, Pair<Long, List<TableGroup>>>()
    private var refusedAfter: Int? = null
    private var quietUntil = 0L

    /** Reads what is not known yet or has grown old; [first] is the league on screen. */
    suspend fun refresh(first: String? = null, onlyFollowedTeams: Boolean = false) = asking.withLock {
        val today = dayOf(now(), zone())
        val inOrder = competitions(first, onlyFollowedTeams)
        ask {
            for (competition in inOrder) for (date in listOf(today, today.plusDays(1))) {
                val kept = kept()[Day(competition.id, date)]
                if (kept != null && now() - kept.at < if (date == today) TODAY_KEPT_MS else LATER_KEPT_MS) continue
                readDay(competition, date)?.let { return@ask it }
            }
            null
        }
    }

    /** Looks again at games that are on. Called while they are on screen; the fewer requests are left, the rarer. */
    suspend fun live(first: String? = null) = asking.withLock {
        val every = liveEveryMs(service.left()) ?: return@withLock
        val time = now()
        ask(onlyIfNeeded = true) {
            for (competition in competitions(first)) for ((day, kept) in kept().toList()) {
                if (day.competition != competition.id || kept.games.none { it.mayBeOn(time) }) continue
                if (time - kept.at >= every * kept.pages) readDay(competition, day.date)?.let { return@ask it }
            }
            null
        }
    }

    /** The table of a league, or null when it can't be had now. */
    suspend fun table(competition: Competition): List<TableGroup>? = asking.withLock {
        tables[competition.id]?.takeIf { (at, _) -> now() - at < TABLE_KEPT_MS }?.let { return@withLock it.second }
        var found: List<TableGroup>? = null
        ask {
            val number = if (competition.isSoccer) leagueNumber(competition).let { (number, problem) -> number ?: return@ask problem } else null
            for (year in seasons(competition, dayOf(now(), zone()))) {
                val groups = mutableListOf<TableGroup>()
                do {
                    val body = when (
                        val reply = if (number != null) service.get("${competition.sport}/standings", "leagueId" to number, "season" to "$year")
                        else service.get("${competition.sport}/standings", "leagueType" to competition.league, "year" to "$year", "limit" to "10", "offset" to "${groups.size}")
                    ) {
                        is Reply.Body -> reply.text
                        else -> return@ask problemOf(reply)
                    }
                    val page = readTable(body) ?: return@ask ScheduleProblem.UNREACHABLE
                    groups += page
                } while (number == null && page.size == 10 && groups.size < MOST_GROUPS)
                val filled = groups.filter { it.rows.isNotEmpty() }
                if (filled.isEmpty()) continue
                found = filled
                tables[competition.id] = now() to filled
                break
            }
            null
        }
        found
    }

    private fun competitions(first: String?, onlyFollowedTeams: Boolean = false): List<Competition> {
        val month = dayOf(now(), zone()).monthValue
        val choices = settings.choices.value
        val spaces = choices.teams.keys.map { it.substringBefore(':') }.toSet()
        return choices.competitions.mapNotNull(Competitions::of).filter { month in it.months && (!onlyFollowedTeams || it.teamSpace in spaces) }
            .sortedBy { if (it.id == first) 0 else if (it.teamSpace in spaces) 1 else 2 }
    }

    /** Runs [work], which stops at the first problem it returns, unless there is a reason to keep quiet. */
    private suspend fun ask(onlyIfNeeded: Boolean = false, work: suspend () -> ScheduleProblem?) {
        val problem = when {
            settings.key() == null -> ScheduleProblem.NO_KEY
            refusedAfter == settings.keySaves -> ScheduleProblem.REFUSED
            now() < quietUntil -> ScheduleProblem.UNREACHABLE
            else -> work()
        }
        if (problem == ScheduleProblem.REFUSED) refusedAfter = settings.keySaves
        if (problem == ScheduleProblem.UNREACHABLE && now() >= quietUntil) quietUntil = now() + QUIET_MS
        show(problem ?: _state.value.problem.takeIf { onlyIfNeeded && it != ScheduleProblem.UNREACHABLE })
    }

    private suspend fun show(problem: ScheduleProblem?) {
        val today = dayOf(now(), zone())
        val followed = settings.choices.value.competitions
        val games = kept().filterKeys { it.competition in followed && it.date in today.minusDays(1)..today.plusDays(1) }
            .flatMap { (day, kept) -> if (day.date < today) kept.games.filter { it.mayBeOn(now()) } else kept.games }.distinctBy { it.id }
        _state.value = ScheduleState(games, problem)
    }

    private suspend fun readDay(competition: Competition, date: LocalDate): ScheduleProblem? {
        val number = if (competition.isSoccer) leagueNumber(competition).let { (number, problem) -> if (problem != null) return problem else number ?: return null } else null
        val games = mutableListOf<ScheduledGame>()
        var pages = 0
        do {
            val reply = service.get(
                "${competition.sport}/matches", if (number != null) "leagueId" to number else "league" to competition.league,
                "date" to date.toString(), "timezone" to zone().id, "limit" to "$PAGE", "offset" to "${pages * PAGE}"
            )
            if (reply !is Reply.Body) return problemOf(reply)
            val page = readGames(competition, reply.text) ?: return ScheduleProblem.UNREACHABLE
            games += page.games
            pages++
        } while (pages * PAGE < page.total && pages < MOST_PAGES)
        kept()[Day(competition.id, date)] = Kept(now(), pages, games)
        save()
        // The first reading of all leagues takes a while on a slow line.
        show(_state.value.problem)
        return null
    }

    private fun problemOf(reply: Reply): ScheduleProblem? = when (reply) {
        Reply.Refused -> ScheduleProblem.REFUSED
        Reply.UsedUp -> ScheduleProblem.USED_UP
        Reply.Unreachable -> ScheduleProblem.UNREACHABLE
        is Reply.Body -> null
    }

    /** The service's number for a soccer league, looked up once; no number and no problem when it knows no such league. */
    private suspend fun leagueNumber(competition: Competition): Pair<String?, ScheduleProblem?> {
        val file = context.getSharedPreferences("sports_leagues", Context.MODE_PRIVATE)
        // Under its name too, so that a corrected name is looked up again.
        val kept = "${competition.id}:${competition.league}"
        file.getString(kept, null)?.let { return it.ifEmpty { null } to null }
        val reply = service.get("${competition.sport}/leagues", "leagueName" to competition.league)
        if (reply !is Reply.Body) return null to problemOf(reply)
        val leagues = runCatching { JSONObject(reply.text).getJSONArray("data").let { list -> (0 until list.length()).map(list::getJSONObject) } }
            .getOrNull() ?: return null to ScheduleProblem.UNREACHABLE
        val number = leagues.firstOrNull { league ->
            league.optString("name").equals(competition.league, ignoreCase = true) &&
                (competition.country == null || league.optJSONObject("country")?.optString("name").equals(competition.country, ignoreCase = true))
        }?.optString("id").orEmpty()
        file.edit().putString(kept, number).apply()
        return number.ifEmpty { null } to null
    }

    private suspend fun kept(): MutableMap<Day, Kept> = days ?: withContext(Dispatchers.IO) {
        File(context.cacheDir, KEPT_WITHOUT_BADGES).delete()
        runCatching {
            val list = JSONArray(file().readText())
            (0 until list.length()).map(list::getJSONObject).associateTo(mutableMapOf()) { day ->
                Day(day.getString("competition"), LocalDate.parse(day.getString("date"))) to
                    Kept(day.getLong("at"), day.getInt("pages"), day.getJSONArray("games").let { games -> (0 until games.length()).map { gameOf(games.getJSONObject(it)) } })
            }
        }.getOrDefault(mutableMapOf())
    }.also { days = it }

    private suspend fun save() = withContext(Dispatchers.IO) {
        val kept = kept()
        kept.keys.removeAll { it.date < dayOf(now(), zone()).minusDays(1) }
        val text = JSONArray(kept.map { (day, what) ->
            JSONObject().put("competition", day.competition).put("date", day.date.toString()).put("at", what.at).put("pages", what.pages)
                .put("games", JSONArray(what.games.map(::jsonOf)))
        }).toString()
        runCatching { file().writeText(text) }
        Unit
    }

    private fun file() = File(context.cacheDir, "sports_schedule_2.json")

    companion object {
        /** Up to 1.0.0 the days were kept here, without the teams' badges; they must be read again to have them. */
        private const val KEPT_WITHOUT_BADGES = "sports_schedule.json"
        private const val HOUR_MS = 60 * 60_000L
        private const val TODAY_KEPT_MS = 6 * HOUR_MS
        private const val LATER_KEPT_MS = 24 * HOUR_MS
        private const val TABLE_KEPT_MS = 12 * HOUR_MS
        private const val QUIET_MS = 10 * 60_000L
        private const val PAGE = 100
        private const val MOST_PAGES = 3
        private const val MOST_GROUPS = 40

        /** Null keeps the last requests of the day for schedules. */
        fun liveEveryMs(left: Int): Long? = when {
            left > 45 -> 5 * 60_000L
            left > 25 -> 10 * 60_000L
            left > 10 -> 20 * 60_000L
            else -> null
        }

        /** Seasons to look for a table in, the likeliest first. */
        internal fun seasons(competition: Competition, day: LocalDate): List<Int> {
            val started = if (competition.withinOneYear || day.monthValue >= 7) day.year else day.year - 1
            // Whether a basketball season is named after its first or its last year, the documentation does not say.
            return if (competition.sport == "nba") listOf(started + 1, started) else listOf(started)
        }

        private fun jsonOf(team: SportsTeam) = JSONObject().put("key", team.key).put("name", team.name).put("short", team.short).put("abbreviation", team.abbreviation)
            .put("logo", team.logo)
        private fun teamOf(json: JSONObject) =
            SportsTeam(json.getString("key"), json.getString("name"), json.getString("short"), json.optString("abbreviation").ifEmpty { null },
                json.optString("logo").ifEmpty { null })

        private fun jsonOf(game: ScheduledGame) = JSONObject().put("id", game.id).put("competition", game.competition).put("home", jsonOf(game.home))
            .put("away", jsonOf(game.away)).put("startsAt", game.startsAt).put("phase", game.phase.name).put("minute", game.minute)
            .put("homeScore", game.score?.home).put("awayScore", game.score?.away).put("period", game.period)

        private fun gameOf(json: JSONObject) = ScheduledGame(
            json.getString("id"), json.getString("competition"), teamOf(json.getJSONObject("home")), teamOf(json.getJSONObject("away")),
            json.getLong("startsAt"), GamePhase.valueOf(json.getString("phase")),
            if (json.has("homeScore")) GameScore(json.getInt("homeScore"), json.getInt("awayScore")) else null,
            if (json.has("minute")) json.getInt("minute") else null,
            if (json.has("period")) json.getInt("period") else null
        )
    }
}
