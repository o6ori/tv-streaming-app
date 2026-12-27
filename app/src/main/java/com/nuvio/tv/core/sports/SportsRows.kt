package com.nuvio.tv.core.sports

/** One row of the Sports page. */
sealed interface SportsRow {
    val events: List<SportsEvent>

    data class Live(override val events: List<SportsEvent>) : SportsRow
    data class Soon(override val events: List<SportsEvent>) : SportsRow
    data class Group(val name: String?, override val events: List<SportsEvent>) : SportsRow
}

private const val HOUR_MS = 3_600_000L

/** The longest games, with overtime, are over by then. */
private const val GAME_MS = 5 * HOUR_MS
private const val AHEAD_MS = 7 * 24 * HOUR_MS
private val ALWAYS_ON = setOf("tv", "channel")

fun SportsEvent.isLive(now: Long): Boolean = startsAt != null && startsAt <= now && now - startsAt < GAME_MS

fun sportsRows(events: List<SportsEvent>, now: Long): List<SportsRow> {
    val live = events.filter { it.isLive(now) }
    val soon = events.filter { it.startsAt != null && it.startsAt > now && it.startsAt - now < AHEAD_MS }.sortedBy { it.startsAt }
    val channels = events.filter { it.startsAt == null || (it.type.lowercase() in ALWAYS_ON && now - it.startsAt >= GAME_MS) }
        .groupBy { it.group }
    return buildList {
        if (live.isNotEmpty()) add(SportsRow.Live(live))
        if (soon.isNotEmpty()) add(SportsRow.Soon(soon))
        channels.filterKeys { it != null }.forEach { (name, those) -> add(SportsRow.Group(name, those)) }
        channels[null]?.let { add(SportsRow.Group(null, it)) }
    }
}
