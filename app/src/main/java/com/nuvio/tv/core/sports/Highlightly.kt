package com.nuvio.tv.core.sports

import android.content.Context
import androidx.core.content.edit
import com.nuvio.tv.core.server.SetupAnswer
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONArray
import org.json.JSONObject

/**
 * Schedules, scores and tables from highlightly.net, asked with the owner's own free key. That key has 100 requests a
 * day for all sports together; at most [PER_DAY] of them are used, counted here and corrected by what the service says.
 */
class Highlightly(
    client: OkHttpClient,
    private val settings: ScoreSettings,
    context: Context,
    private val base: HttpUrl,
    private val now: () -> Long
) {
    sealed interface Reply {
        data class Body(val text: String) : Reply
        data object Refused : Reply
        data object UsedUp : Reply
        data object Unreachable : Reply
    }

    private val client by lazy {
        client.newBuilder().cache(null).callTimeout(20, TimeUnit.SECONDS)
            .apply { interceptors().removeAll { it is HttpLoggingInterceptor } }.build()
    }
    private val file by lazy { context.getSharedPreferences("sports_requests", Context.MODE_PRIVATE) }

    /** The service counts its days in UTC as far as it says. */
    private fun today() = now() / DAY_MS

    /** Requests that may still be made today. */
    fun left(): Int = if (file.getLong("day", -1) == today()) file.getInt("left", PER_DAY) else PER_DAY

    private fun keepLeft(left: Int) = file.edit { putLong("day", today()).putInt("left", left.coerceIn(0, PER_DAY)) }

    suspend fun get(path: String, vararg parameters: Pair<String, String?>): Reply =
        settings.key()?.let { ask(it, path, *parameters) } ?: Reply.Refused

    private suspend fun ask(key: String, path: String, vararg parameters: Pair<String, String?>): Reply {
        if (left() <= 0) return Reply.UsedUp
        keepLeft(left() - 1)
        val url = base.newBuilder().addPathSegments(path)
            .apply { parameters.forEach { (name, value) -> if (value != null) addQueryParameter(name, value) } }.build()
        return try {
            runInterruptible(Dispatchers.IO) {
                client.newCall(Request.Builder().url(url).header("x-rapidapi-key", key).build()).execute().use { response ->
                    response.header("x-ratelimit-requests-remaining")?.toIntOrNull()?.let { keepLeft(minOf(left(), it - RESERVE)) }
                    when {
                        response.isSuccessful -> Reply.Body(response.body.string())
                        response.code == 401 || response.code == 403 -> Reply.Refused
                        response.code == 429 -> Reply.UsedUp.also { keepLeft(0) }
                        else -> Reply.Unreachable
                    }
                }
            }
        } catch (_: IOException) {
            Reply.Unreachable
        }
    }

    /** A key from the phone: tried first, and only one that works is kept. */
    suspend fun saveKey(typed: String): SetupAnswer {
        val key = typed.trim()
        if (!ScoreSettings.looksLikeKey(key)) return SetupAnswer.WRONG_SHAPE
        val day = Instant.ofEpochMilli(now()).toString().take(10)
        return when (ask(key, "nba/matches", "date" to day, "limit" to "1")) {
            Reply.Refused -> SetupAnswer.REFUSED
            Reply.Unreachable -> SetupAnswer.UNREACHABLE
            // A key that is used up for today is a real one.
            is Reply.Body, Reply.UsedUp -> settings.saveKey(key)
        }
    }

    companion object {
        const val BASE = "https://sports.highlightly.net/"
        const val PER_DAY = 90
        private const val RESERVE = 10
        private const val DAY_MS = 24 * 60 * 60_000L
    }
}

data class GamesPage(val games: List<ScheduledGame>, val total: Int)

private fun JSONArray?.objects(): List<JSONObject> = this?.let { list -> (0 until list.length()).mapNotNull(list::optJSONObject) }.orEmpty()
private fun JSONObject.text(name: String): String? = if (isNull(name)) null else optString(name).trim().takeIf { it.isNotEmpty() }

/** Null for something that is no answer of the service at all; a game that says too little is left out. */
fun readGames(competition: Competition, body: String): GamesPage? {
    val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
    val data = root.optJSONArray("data") ?: return null
    val games = data.objects().mapNotNull { game ->
        val start = game.text("date")?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
        val state = game.optJSONObject("state")
        val phase = phaseOf(state?.text("description"))
        ScheduledGame(
            id = "${competition.sport}:${game.text("id") ?: return@mapNotNull null}",
            competition = competition.id,
            home = teamOf(competition, game.optJSONObject("homeTeam")) ?: return@mapNotNull null,
            away = teamOf(competition, game.optJSONObject("awayTeam")) ?: return@mapNotNull null,
            startsAt = start ?: return@mapNotNull null,
            phase = phase,
            score = if (phase == GamePhase.ON || phase == GamePhase.OVER) scoreOf(state?.optJSONObject("score")) else null,
            minute = if (competition.isSoccer && phase == GamePhase.ON) state?.optInt("clock", 0)?.takeIf { it > 0 } else null,
            period = if (competition.sport in WITH_PERIODS && phase == GamePhase.ON) state?.optInt("period", 0)?.takeIf { it in 1..9 } else null
        )
    }
    return GamesPage(games, root.optJSONObject("pagination")?.optInt("totalCount", data.length()) ?: data.length())
}

private val WITH_PERIODS = setOf("american-football", "nba")

private fun teamOf(competition: Competition, team: JSONObject?): SportsTeam? {
    team ?: return null
    val name = team.text("displayName") ?: team.text("name") ?: return null
    return SportsTeam("${competition.teamSpace}:${team.text("id") ?: return null}", name, team.text("name") ?: name, team.text("abbreviation"),
        team.text("logo")?.takeIf { it.startsWith("https://") })
}

private fun phaseOf(description: String?): GamePhase = when (description?.lowercase()) {
    "scheduled", "not started", "to be announced" -> GamePhase.COMING
    "finished", "finished after penalties", "finished after extra time", "awarded" -> GamePhase.OVER
    "in progress", "end period", "period end", "half time", "first half", "second half", "extra time", "break time", "penalties",
    "rain delay", "interrupted" -> GamePhase.ON
    else -> GamePhase.OFF
}

/** Football and soccer say "21 - 7", home first; basketball and baseball list the points of each part. */
private fun scoreOf(score: JSONObject?): GameScore? {
    score ?: return null
    fun sum(list: JSONArray?) = list?.let { (0 until it.length()).sumOf { at -> it.optInt(at, 0) } }
    fun side(name: String) = sum(score.optJSONArray(name + "Team")) ?: sum(score.optJSONObject(name)?.optJSONArray("innings"))
    val home = side("home")
    val away = side("away")
    if (home != null && away != null) return GameScore(home, away)
    val (first, second) = Regex("""(\d+)\s*-\s*(\d+)""").find(score.text("current") ?: return null)?.destructured ?: return null
    return GameScore(first.toInt(), second.toInt())
}

/** Soccer's tables, and the lists of figures that the American leagues have instead. Null for no answer at all. */
fun readTable(body: String): List<TableGroup>? {
    val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
    root.optJSONArray("groups")?.let { groups ->
        return groups.objects().map { group ->
            TableGroup(group.text("name").orEmpty(), group.optJSONArray("standings").objects().mapIndexedNotNull { at, row ->
                val total = row.optJSONObject("total")
                TableRow(
                    row.optInt("position", at + 1), row.optJSONObject("team")?.text("name") ?: return@mapIndexedNotNull null,
                    total?.let { "${it.optInt("wins")}-${it.optInt("draws")}-${it.optInt("loses")}" }, row.text("points")
                )
            })
        }
    }
    return (root.optJSONArray("data") ?: return null).objects().map { group ->
        TableGroup(group.text("leagueName").orEmpty(), group.optJSONArray("data").objects().mapIndexedNotNull { at, row ->
            val team = row.optJSONObject("team") ?: row
            val figures = (row.optJSONArray("statistics") ?: row.optJSONArray("stats")).objects().flatMap { figure ->
                val value = figure.text("value") ?: figure.text("displayValue") ?: return@flatMap emptyList()
                listOfNotNull(figure.text("displayName"), figure.text("description"), figure.text("abbreviation")).map { it.lowercase() to value }
            }.toMap()
            val won = figures["wins"] ?: figures["w"]
            val lost = figures["losses"] ?: figures["l"]
            TableRow(
                at + 1, team.text("displayName") ?: team.text("name") ?: return@mapIndexedNotNull null,
                figures["overall"] ?: if (won != null && lost != null) listOfNotNull(won, lost, figures["ties"]?.takeIf { it != "0" }).joinToString("-") else null,
                null
            )
        })
    }
}
