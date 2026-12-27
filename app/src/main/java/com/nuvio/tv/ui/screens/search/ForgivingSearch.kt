package com.nuvio.tv.ui.screens.search

import com.nuvio.tv.core.util.normalizeForMatching

/** Below this many letters one slip makes a different word, so only exact matches count. */
private const val MIN_FORGIVEN_LETTERS = 4
private const val LETTERS_FOR_TWO_SLIPS = 9
private const val LETTERS_FOR_THREE_SLIPS = 14
private const val LOOSER_LETTERS = 4
private const val MAX_LOOSER_QUERIES = 2
private val SMALL_WORDS = setOf("the", "and", "of", "a", "an")

private fun slipsForgiven(letters: Int): Int = when {
    letters < MIN_FORGIVEN_LETTERS -> 0
    letters < LETTERS_FOR_TWO_SLIPS -> 1
    letters < LETTERS_FOR_THREE_SLIPS -> 2
    else -> 3
}

private class Closeness(val slips: Int, val fromStart: Boolean, val whole: Boolean)

/**
 * How many slips (a letter missing, extra, wrong, or swapped with its neighbour) lie between
 * [query] and the start of any word of [title], or null when that is more than a typo. Spaces,
 * accents and punctuation do not count.
 */
internal fun titleDistance(query: String, title: String): Int? = closeness(query, title)?.slips

private fun closeness(query: String, title: String): Closeness? {
    val wanted = query.normalizeForMatching().replace(" ", "")
    if (wanted.isEmpty()) return null
    val words = title.normalizeForMatching().split(' ').filter { it.isNotEmpty() }
    val allowed = slipsForgiven(wanted.length)
    return words.indices.mapNotNull { first ->
        val rest = words.drop(first).joinToString("")
        val slips = slipsToStartOf(wanted, rest)
        if (slips > allowed) null
        else Closeness(slips, first == 0, first == 0 && rest.length <= wanted.length + slips)
    }.minWithOrNull(CLOSEST_FIRST)
}

private val CLOSEST_FIRST = compareBy<Closeness>({ it.slips }, { !it.whole }, { !it.fromStart })

/** The fewest slips that turn [wanted] into some beginning of [text]. */
private fun slipsToStartOf(wanted: String, text: String): Int {
    var beforeLast = IntArray(0)
    var last = IntArray(text.length + 1) { it }
    for (i in 1..wanted.length) {
        val row = IntArray(text.length + 1)
        row[0] = i
        for (j in 1..text.length) {
            var cost = minOf(last[j] + 1, row[j - 1] + 1, last[j - 1] + if (wanted[i - 1] == text[j - 1]) 0 else 1)
            if (i > 1 && j > 1 && wanted[i - 1] == text[j - 2] && wanted[i - 2] == text[j - 1]) {
                cost = minOf(cost, beforeLast[j - 2] + 1)
            }
            row[j] = cost
        }
        beforeLast = last
        last = row
    }
    return last.min()
}

/** The [items] whose name is a typo or less away from [query], nearest first, otherwise in the order given. */
internal fun <T> nearestTitles(query: String, items: List<T>, name: (T) -> String): List<T> =
    items.mapNotNull { item -> closeness(query, name(item))?.let { item to it } }
        .sortedWith(compareBy(CLOSEST_FIRST) { it.second })
        .map { it.first }

/**
 * What to ask the add-ons for when [query] itself found nothing like it: they match letters
 * exactly, but the beginning of a word is usually typed right.
 */
internal fun looserQueries(query: String): List<String> {
    val words = query.normalizeForMatching().split(' ')
        .filter { it.length >= MIN_FORGIVEN_LETTERS && it !in SMALL_WORDS }
        .distinct()
    val starts = words.sortedByDescending { it.length }.map { it.take(LOOSER_LETTERS) }.distinct().take(MAX_LOOSER_QUERIES)
    val single = query.normalizeForMatching().split(' ').size == 1
    return if (single) starts + starts.map { it.dropLast(1) } else starts
}
