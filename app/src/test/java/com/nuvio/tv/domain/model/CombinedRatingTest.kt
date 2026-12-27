package com.nuvio.tv.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CombinedRatingTest {
    private fun combined(ratings: MDBListRatings) = combinedRating(ratings)?.let { Math.round(it.outOfTen * 10) / 10.0 to it.sources }

    @Test
    fun `each score is brought to ten before the mean`() {
        assertEquals(8.0 to 3, combined(MDBListRatings(imdb = 8.0, tomatoes = 90.0, metacritic = 70.0)))
        assertEquals(8.0 to 2, combined(MDBListRatings(letterboxd = 4.0, imdb = 8.0)))
        assertEquals(7.5 to 3, combined(MDBListRatings(trakt = 80.0, tmdb = 70.0, mal = 7.5)))
        assertEquals(7.0 to 2, combined(MDBListRatings(tmdb = 7.5, imdb = 6.5)))
    }

    @Test
    fun `the two Rotten Tomatoes scores are one source`() {
        assertEquals(7.0 to 2, combined(MDBListRatings(imdb = 6.0, tomatoes = 90.0, audience = 70.0)))
    }

    @Test
    fun `one source is not a combination and a zero is no score`() {
        assertNull(combined(MDBListRatings(imdb = 8.0)))
        assertNull(combined(MDBListRatings(tomatoes = 90.0, audience = 70.0)))
        assertNull(combined(MDBListRatings(imdb = 8.0, metacritic = 0.0)))
        assertNull(combined(MDBListRatings()))
    }
}
