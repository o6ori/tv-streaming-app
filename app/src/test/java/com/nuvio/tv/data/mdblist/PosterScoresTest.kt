package com.nuvio.tv.data.mdblist

import com.nuvio.tv.domain.model.MDBListRatings
import com.nuvio.tv.domain.model.MDBListSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PosterScoresTest {
    private val all = ScoreSource.entries.toSet()
    private val asked = mutableListOf<String>()
    private var rested = 10_000L
    private var now = 0L

    private fun TestScope.book(answer: (String) -> MDBListRatings? = { MDBListRatings(imdb = 7.0) }) =
        PosterScoreBook(this, { rested }, { now }) { id, _ -> asked += id; answer(id) }

    @Test
    fun `each score is written the way its source writes it`() {
        val scores = posterScores(MDBListRatings(imdb = 7.84, tomatoes = 91.0, metacritic = 74.0), all)
        assertEquals(listOf("7.8", "91%", "74"), scores.map { it.text })
        assertEquals(ScoreSource.entries, scores.map { it.source })
    }

    @Test
    fun `a missing score leaves no gap and nothing chosen shows nothing`() {
        val ratings = MDBListRatings(imdb = 6.0, metacritic = 50.0)
        assertEquals(listOf("6.0", "50"), posterScores(ratings, all).map { it.text })
        assertEquals(listOf("50"), posterScores(ratings, setOf(ScoreSource.METACRITIC)).map { it.text })
        assertEquals(emptyList<PosterScore>(), posterScores(ratings, emptySet()))
    }

    @Test
    fun `a tomato under sixty is a rotten one`() {
        assertEquals(true, posterScores(MDBListRatings(tomatoes = 41.0), all).single().low)
        assertEquals(false, posterScores(MDBListRatings(tomatoes = 60.0), all).single().low)
    }

    @Test
    fun `settings decide the sources`() {
        assertEquals(emptySet<ScoreSource>(), MDBListSettings(enabled = false).scoresOnPosters())
        assertEquals(emptySet<ScoreSource>(), MDBListSettings(enabled = true, showOnPosters = false).scoresOnPosters())
        assertEquals(setOf(ScoreSource.IMDB, ScoreSource.METACRITIC),
            MDBListSettings(enabled = true, showTomatoes = false).scoresOnPosters())
    }

    @Test
    fun `a title is asked for once however many posters it has`() = runTest {
        val book = book()
        book.choose(all)
        val first = book.ratings("tt1", "movie")
        val second = book.ratings("tt1", "movie")
        advanceUntilIdle()
        assertEquals(7.0, first.value?.imdb)
        assertEquals(7.0, second.value?.imdb)
        book.ratings("tt1", "movie")
        advanceUntilIdle()
        assertEquals(listOf("tt1"), asked)
    }

    @Test
    fun `nothing is asked while scores are off and everything on screen is asked once they are on`() = runTest {
        val book = book()
        val shown = book.ratings("tt1", "movie")
        advanceUntilIdle()
        assertEquals(emptyList<String>(), asked)
        book.choose(all)
        advanceUntilIdle()
        assertEquals(7.0, shown.value?.imdb)
    }

    @Test
    fun `asking waits until the remote rests`() = runTest {
        rested = 0
        val book = book()
        book.choose(all)
        book.ratings("tt1", "movie")
        advanceTimeBy(3_000)
        assertEquals(emptyList<String>(), asked)
        rested = 600
        advanceTimeBy(700)
        assertEquals(listOf("tt1"), asked)
    }

    @Test
    fun `a look-up that failed is not tried again at once`() = runTest {
        val book = book { null }
        book.choose(all)
        assertNull(book.ratings("tt1", "movie").value)
        advanceUntilIdle()
        book.ratings("tt1", "movie")
        advanceUntilIdle()
        assertEquals(1, asked.size)
        now = 11 * 60_000L
        book.ratings("tt1", "movie")
        advanceUntilIdle()
        assertEquals(2, asked.size)
    }
}
