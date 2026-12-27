package com.nuvio.tv.core.scout

import com.nuvio.tv.core.scout.DiscoverDeck.Stage
import com.nuvio.tv.domain.model.ScoutPick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverDeckTest {
    private val day = 24L * 60 * 60 * 1000
    private var clock = 1_000 * day
    private fun film(id: Int) = ScoutPick(tmdbId = id, tv = false, name = "Film $id")

    private inner class Actions : DiscoverActions {
        val saved = linkedSetOf<String>()
        val seen = linkedSetOf<String>()
        val rests = HashMap<String, Long>()
        var private = false
        var slow = 0L
        override suspend fun save(pick: ScoutPick, saved: Boolean): Boolean {
            delay(slow)
            return if (saved) this.saved.add(pick.key) else this.saved.remove(pick.key)
        }
        override suspend fun seen(pick: ScoutPick, seen: Boolean) = if (seen) this.seen.add(pick.key) else this.seen.remove(pick.key)
        override suspend fun rests(): Map<String, Long> = rests
        override suspend fun rest(key: String, since: Long?) { if (since == null) rests.remove(key) else rests[key] = since }
        override fun private() = private
    }

    private val actions = Actions()
    private fun TestScope.deck(vararg pages: List<ScoutPick>?) =
        DiscoverDeck(backgroundScope, actions, { clock }) { page -> if (page > pages.size) emptyList() else pages[page - 1] }.also { runCurrent() }

    @Test
    fun `a skipped title rests 60 days`() = runTest {
        val first = deck(listOf(film(1), film(2)))
        assertEquals(film(1), first.current.value)
        first.skip()
        runCurrent()
        assertEquals(film(2), first.current.value)
        clock += 59 * day
        assertEquals(film(2), deck(listOf(film(1), film(2))).current.value)
        clock += day
        assertEquals(film(1), deck(listOf(film(1), film(2))).current.value)
    }

    @Test
    fun `leaving right after an answer still writes it`() = runTest {
        val page = CoroutineScope(backgroundScope.coroutineContext + Job(backgroundScope.coroutineContext[Job]))
        val deck = DiscoverDeck(page, actions, { clock }, writing = backgroundScope) { listOf(film(it)) }
        runCurrent()
        actions.slow = 2_000
        deck.save()
        deck.close()
        page.cancel()
        advanceTimeBy(2_100)
        assertEquals(setOf("movie:1"), actions.saved)
    }

    @Test
    fun `seen marks it watched, but not while viewing is private`() = runTest {
        val deck = deck(listOf(film(1), film(2), film(3)))
        deck.seen()
        runCurrent()
        actions.private = true
        deck.seen()
        runCurrent()
        assertEquals(setOf("movie:1"), actions.seen)
        assertEquals(film(3), deck.current.value)
        assertTrue(actions.rests.isEmpty())
        deck.undo()
        runCurrent()
        assertEquals(film(2), deck.current.value)
        assertEquals(setOf("movie:1"), actions.seen)
    }

    @Test
    fun `undo takes back the last answers everywhere, newest first`() = runTest {
        val deck = deck(listOf(film(1), film(2), film(3), film(4)))
        assertFalse(deck.canUndo.value)
        deck.save(); deck.skip(); deck.seen()
        runCurrent()
        assertEquals(listOf(setOf("movie:1"), setOf("movie:2"), setOf("movie:3")), listOf(actions.saved, actions.rests.keys, actions.seen))
        deck.undo()
        runCurrent()
        assertEquals(film(3), deck.current.value)
        assertTrue(actions.seen.isEmpty())
        deck.undo(); deck.undo()
        runCurrent()
        assertEquals(film(1), deck.current.value)
        assertTrue(actions.saved.isEmpty() && actions.rests.isEmpty())
        assertFalse(deck.canUndo.value)
        deck.undo()
        assertEquals(film(1), deck.current.value)
    }

    @Test
    fun `undo waits for a slow answer, and leaves alone what was saved before`() = runTest {
        actions.slow = 500
        val deck = deck(listOf(film(1), film(2)))
        deck.save(); deck.undo()
        testScheduler.advanceTimeBy(2_000)
        runCurrent()
        assertTrue(actions.saved.isEmpty())
        actions.saved += "movie:1"
        deck.save(); deck.undo()
        testScheduler.advanceTimeBy(2_000)
        runCurrent()
        assertEquals(setOf("movie:1"), actions.saved)
    }

    @Test
    fun `an empty deck says so, and undo still works there`() = runTest {
        assertEquals(Stage.EMPTY, deck().stage.value)
        val deck = deck(listOf(film(1)))
        assertEquals(Stage.SHOWING, deck.stage.value)
        deck.skip()
        runCurrent()
        assertEquals(Stage.EMPTY, deck.stage.value)
        assertNull(deck.current.value)
        deck.undo()
        assertEquals(Stage.SHOWING, deck.stage.value)
        assertEquals(film(1), deck.current.value)
    }

    @Test
    fun `without a connection it says that instead, and can try again`() = runTest {
        var online = false
        val deck = DiscoverDeck(backgroundScope, actions, { clock }) { page -> if (!online) null else if (page == 1) listOf(film(1)) else emptyList() }
        runCurrent()
        assertEquals(Stage.UNREACHABLE, deck.stage.value)
        online = true
        deck.retry()
        runCurrent()
        assertEquals(film(1), deck.current.value)
    }

    @Test
    fun `no title comes twice, and only the next one is there to load ahead`() = runTest {
        val deck = deck(listOf(film(1), film(2)), listOf(film(2), film(3)), listOf(film(1)))
        val shown = ArrayList<ScoutPick>()
        while (deck.current.value != null) {
            shown += deck.current.value!!
            val ahead = deck.next.value
            deck.skip()
            runCurrent()
            assertEquals(ahead, deck.current.value)
        }
        assertEquals(listOf(film(1), film(2), film(3)), shown)
    }
}
