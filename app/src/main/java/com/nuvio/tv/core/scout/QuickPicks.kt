package com.nuvio.tv.core.scout

import com.nuvio.tv.domain.model.ScoutPick
import java.util.Random

/** One press instead of a question: a film that fits the evening, something calm before sleep, or anything good. */
enum class QuickPick(val code: String) { UNDER_100_MIN("u"), BEDTIME("b"), SURPRISE("s") }

private const val FILM_BELOW_MINUTES = 100
private const val BEDTIME_MINUTES = 60
private const val HORROR = 27
private const val THRILLER = 53
private const val CRIME = 80
private const val MYSTERY = 9648
private const val COMEDY = 35

/** TMDB has no thriller genre for series; its crime and mystery series are the nearest, unless they are comedies too. */
private fun ScoutPick.calm(): Boolean = when {
    HORROR in genres || THRILLER in genres -> false
    tv && (CRIME in genres || MYSTERY in genres) -> COMEDY in genres
    else -> true
}

/** Whether a title is worth looking up the length of, before that costs a request. */
fun quickPickMay(kind: QuickPick, pick: ScoutPick): Boolean = when (kind) {
    QuickPick.UNDER_100_MIN -> !pick.tv
    QuickPick.BEDTIME -> pick.calm()
    QuickPick.SURPRISE -> true
}

/**
 * The titles of [picks] that suit, in their order. A title of unknown length is left out. A surprise is one title, and
 * with [seed] one higher each time it is never the same one twice in a row.
 */
fun quickPick(
    kind: QuickPick,
    picks: List<ScoutPick>,
    details: Map<String, ScoutPickDetail>,
    seed: Long
): List<ScoutPick> {
    fun minutes(pick: ScoutPick): Int = details[pick.key]?.minutes?.takeIf { it > 0 } ?: Int.MAX_VALUE
    return when (kind) {
        QuickPick.UNDER_100_MIN -> picks.filter { quickPickMay(kind, it) && minutes(it) < FILM_BELOW_MINUTES }
        QuickPick.BEDTIME -> picks.filter { quickPickMay(kind, it) && minutes(it) <= BEDTIME_MINUTES }
        QuickPick.SURPRISE -> {
            // A fixed shuffle of the same titles, however they were ordered, and one step along it each time.
            val shuffled = picks.distinctBy { it.key }.sortedBy { it.key }.shuffled(Random(picks.size.toLong()))
            if (shuffled.isEmpty()) emptyList() else listOf(shuffled[Math.floorMod(seed, shuffled.size)])
        }
    }
}
