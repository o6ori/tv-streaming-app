package com.nuvio.tv.core.sports

import java.text.Normalizer
import kotlin.math.abs

private const val NEAR_MS = 3 * 60 * 60_000L
private const val STARTED_MS = 5 * 60 * 60_000L
private const val SOON_MS = 24 * 60 * 60_000L

private val BETWEEN = Regex("""\s+(?:vs?\.?|@|at|-|–|—)\s+""", RegexOption.IGNORE_CASE)

/** What a link's title says besides its teams. */
private val NOISE = setOf("hd", "fhd", "uhd", "sd", "4k", "1080p", "720p", "60fps", "live", "fc", "cf", "afc", "sc", "ac", "the", "club")

/** Names people use that are no part of the official one. */
private val NICKNAMES = mapOf(
    "man utd" to "manchester united", "man united" to "manchester united", "man city" to "manchester city", "spurs" to "tottenham hotspur",
    "wolves" to "wolverhampton wanderers", "psg" to "paris saint germain", "nottm forest" to "nottingham forest", "barca" to "barcelona",
    "atletico" to "atletico madrid", "inter" to "inter milan", "sixers" to "philadelphia 76ers", "niners" to "san francisco 49ers"
)

private fun words(text: String): List<String> =
    Normalizer.normalize(text, Normalizer.Form.NFD).lowercase().filter { it.isLetterOrDigit() || it.isWhitespace() || it in "-./()&'|:" }
        .replace("'", "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in NOISE }

private class Side(text: String) {
    val said = words(text)
    val known = NICKNAMES[said.joinToString(" ")]?.let(::words)
}

/** 2 when [side] is one of the team's names, 1 when it is only the beginning of the full one, otherwise 0. */
private fun SportsTeam.isCalled(side: Side): Int {
    val full = words(name)
    val nick = words(short)
    val place = if (full.size > nick.size && full.takeLast(nick.size) == nick) full.dropLast(nick.size) else emptyList()
    val names = listOf(full, nick, place, abbreviation?.let(::words).orEmpty()).filter { it.isNotEmpty() }
    return when {
        side.said.isEmpty() -> 0
        side.said in names || side.known != null && side.known in names -> 2
        // "Tottenham" for "Tottenham Hotspur"; where a team has a place of its own, that is tried above and must be whole.
        place.isEmpty() && full.size > side.said.size && full.take(side.said.size) == side.said -> 1
        else -> 0
    }
}

/** The game that [event] shows, or null when none or more than one could be meant. */
fun matchGame(event: SportsEvent, games: List<ScheduledGame>, now: Long): ScheduledGame? {
    val parts = event.title.split(BETWEEN)
    if (parts.size != 2) return null
    // "NFL | Bengals", "EPL: Tottenham": what stands before the first team is no part of it.
    val first = Side(parts[0].substringAfterLast('|').substringAfterLast(": "))
    val second = Side(parts[1].substringBefore('|').substringBefore('[').substringBefore(" - "))
    val hint = " " + words("${event.group.orEmpty()} ${event.title}").joinToString(" ") + " "
    val hinted = Competitions.ALL.filter { competition -> competition.words.any { " $it " in hint } }.map { it.id }.toSet()
    val found = games.mapNotNull { game ->
        val near = if (event.startsAt != null) abs(event.startsAt - game.startsAt) <= NEAR_MS else now - game.startsAt in -SOON_MS..STARTED_MS
        if (!near || hinted.isNotEmpty() && game.competition !in hinted) return@mapNotNull null
        fun both(a: Int, b: Int) = if (a > 0 && b > 0) a + b else 0
        val sure = maxOf(both(game.home.isCalled(first), game.away.isCalled(second)), both(game.away.isCalled(first), game.home.isCalled(second)))
        if (sure > 0) game to sure else null
    }
    val best = found.maxOfOrNull { it.second } ?: return null
    return found.singleOrNull { it.second == best }?.first
}
