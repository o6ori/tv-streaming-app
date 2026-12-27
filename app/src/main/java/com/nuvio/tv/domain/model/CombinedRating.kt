package com.nuvio.tv.domain.model

/** Several scores as one: [outOfTen], made from [sources] of them. */
data class CombinedRating(val outOfTen: Double, val sources: Int)

/**
 * The plain mean of every score the title has, each brought to ten by its own scale. Null when there are fewer than
 * two, since one score is not a combination and shows better under its own name. Viewers' and critics' scores on
 * Rotten Tomatoes are one source, so that the site does not count double.
 */
fun combinedRating(ratings: MDBListRatings): CombinedRating? {
    val rotten = listOfNotNull(ratings.tomatoes, ratings.audience).takeIf { it.isNotEmpty() }?.average()?.div(10)
    val scores = listOfNotNull(
        ratings.imdb,
        rotten,
        ratings.metacritic?.div(10),
        ratings.trakt?.let(::fromHundred),
        // TMDB comes out of 100, or out of 10 when it has a fraction, as formatMDBListRating knows.
        ratings.tmdb?.let(::fromHundred),
        ratings.letterboxd?.times(2),
        ratings.mal
    ).filter { it > 0.0 }
    return if (scores.size < 2) null else CombinedRating(scores.average().coerceAtMost(10.0), scores.size)
}

private fun fromHundred(score: Double) = if (score <= 10.0) score else score / 10
