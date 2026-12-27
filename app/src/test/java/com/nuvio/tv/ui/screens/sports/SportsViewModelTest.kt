package com.nuvio.tv.ui.screens.sports

import com.nuvio.tv.core.sports.LiveLink
import com.nuvio.tv.core.sports.LiveRequest
import com.nuvio.tv.core.sports.LiveRequests
import com.nuvio.tv.core.sports.Competitions
import com.nuvio.tv.core.sports.GamePhase
import com.nuvio.tv.core.sports.ScheduleState
import com.nuvio.tv.core.sports.ScheduledGame
import com.nuvio.tv.core.sports.ScoreChoices
import com.nuvio.tv.core.sports.ScoreSettings
import com.nuvio.tv.core.sports.SportsAnswer
import com.nuvio.tv.core.sports.SportsEvent
import com.nuvio.tv.core.sports.SportsLink
import com.nuvio.tv.core.sports.SportsLinks
import com.nuvio.tv.core.sports.SportsReader
import com.nuvio.tv.core.sports.SportsSchedule
import com.nuvio.tv.core.sports.SportsTeam
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SportsViewModelTest {
    private val quick = SportsLink.Playlist("https://quick", "Quick")
    private val slow = SportsLink.Addon("https://slow", "Slow")
    private val all = MutableStateFlow<List<SportsLink>>(listOf(slow, quick))
    private val links = mockk<SportsLinks>(relaxed = true) { every { all } returns this@SportsViewModelTest.all }
    private val slowAnswer = CompletableDeferred<SportsAnswer>()
    private val reader = mockk<SportsReader>()
    private val games = MutableStateFlow(ScheduleState())
    private val schedule = mockk<SportsSchedule>(relaxed = true) { every { state } returns games }
    private val choices = MutableStateFlow(ScoreChoices())
    private val hasKey = MutableStateFlow(false)
    private val scores = mockk<ScoreSettings>(relaxed = true) {
        every { this@mockk.choices } returns this@SportsViewModelTest.choices
        every { this@mockk.hasKey } returns this@SportsViewModelTest.hasKey
    }
    private fun channel(name: String, from: SportsLink) = SportsEvent("${from.url}:$name", name, null, null, "G", from, name, "tv")

    @Before
    fun main() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        coEvery { reader.read(quick) } returns SportsAnswer.Found(listOf(channel("One", quick)))
        coEvery { reader.read(slow) } coAnswers { slowAnswer.await() }
    }

    @After fun reset() = Dispatchers.resetMain()

    private fun SportsViewModel.until(what: (SportsUiState) -> Boolean): SportsUiState = runBlocking { withTimeout(5_000) { state.first(what) } }
    private fun SportsUiState.titles() = rows.flatMap { it.events }.map { it.title }

    @Test
    fun `a slow link holds up no other, and says so when it can't be reached`() {
        val model = SportsViewModel(links, reader, schedule, scores)
        assertEquals(listOf("Slow"), model.until { it.titles() == listOf("One") }.waiting)
        slowAnswer.complete(SportsAnswer.Unreachable)
        assertEquals(listOf("Slow"), model.until { it.waiting.isEmpty() }.unreachable)
        assertEquals(listOf("One"), model.state.value.titles())
    }

    @Test
    fun `a link that goes takes its channels with it`() {
        val model = SportsViewModel(links, reader, schedule, scores)
        model.until { it.titles() == listOf("One") }
        all.value = listOf(slow)
        assertEquals(listOf(slow), model.until { it.rows.isEmpty() }.links)
    }

    @Test
    fun `what was there stays when a later look fails`() {
        all.value = listOf(quick)
        val model = SportsViewModel(links, reader, schedule, scores)
        model.until { it.titles() == listOf("One") }
        coEvery { reader.read(quick) } returns SportsAnswer.Unreachable
        model.refresh()
        coVerify(timeout = 5_000, exactly = 2) { reader.read(quick) }
        assertEquals(listOf("One"), model.state.value.titles())
    }

    @Test
    fun `coming back soon asks nothing again, coming back later does`() {
        all.value = listOf(quick)
        val model = SportsViewModel(links, reader, schedule, scores)
        model.refresh(nowMs = 1_000_000)
        val before = 2
        model.shown(nowMs = 1_100_000)
        coVerify(exactly = before) { reader.read(quick) }
        model.shown(nowMs = 1_300_000)
        coVerify(exactly = before + 1) { reader.read(quick) }
    }

    @Test
    fun `opening plays the links it found, and says when there are none`() {
        val event = channel("One", quick)
        val request = LiveRequest("One", listOf(LiveLink("https://v/1", "HD")))
        coEvery { reader.open(event) } returns request
        val model = SportsViewModel(links, reader, schedule, scores)
        model.open(event)
        assertEquals(request, model.play.value?.request)
        assertEquals(request, LiveRequests.startingWith("https://v/1"))
        model.played()
        assertNull(model.play.value)

        coEvery { reader.open(event) } returns null
        model.open(event)
        assertNull(model.play.value)
        assertEquals("One", model.state.value.notPlaying)
        assertTrue(model.state.value.opening == null)
    }

    @Test
    fun `a second game picked opens both, and a second one that does not play keeps the first waiting`() {
        val one = channel("One", quick)
        val two = channel("Two", quick)
        val first = LiveRequest("One", listOf(LiveLink("https://v/1", "HD")))
        val second = LiveRequest("Two", listOf(LiveLink("https://v/2", "HD")))
        coEvery { reader.open(one) } returns first
        coEvery { reader.open(two) } returns null
        val model = SportsViewModel(links, reader, schedule, scores)
        model.pairWith(one)
        assertEquals(one, model.state.value.pairing)
        model.open(two)
        assertNull(model.play.value)
        assertEquals("Two", model.state.value.notPlaying)
        assertEquals(one, model.state.value.pairing)

        coEvery { reader.open(two) } returns second
        model.open(two)
        assertEquals(second, model.play.value?.second)
        assertEquals(listOf(first, second), LiveRequests.two)
        assertNull(model.state.value.pairing)

        model.pairWith(one)
        model.pairWith(null)
        assertNull(model.state.value.pairing)
    }

    private fun game(id: String, home: String, away: String, at: Long, phase: GamePhase, competition: String = "nfl") =
        ScheduledGame(id, competition, SportsTeam("$competition:$home", home, home, null), SportsTeam("$competition:$away", away, away, null), at, phase, null, null)

    @Test
    fun `games stand by league, followed teams first, with the link that shows them`() {
        val now = 1_800_000_000_000L
        val list = listOf(
            game("over", "A", "B", now - 9_000_000, GamePhase.OVER), game("later", "C", "D", now + 9_000_000, GamePhase.COMING), game("on", "E", "F", now, GamePhase.ON),
            game("mine", "Bengals", "Steelers", now + 10_000_000, GamePhase.COMING), game("mlb", "G", "H", now, GamePhase.ON, "mlb")
        )
        val event = channel("Bengals v Steelers", quick)
        val rows = gamesRows(list, listOf(event), ScoreChoices(teams = mapOf("nfl:Bengals" to "Bengals")), now)
        assertEquals(listOf(Competitions.NFL, Competitions.MLB), rows.map { it.competition })
        assertEquals(listOf("mine", "on", "later", "over"), rows[0].games.map { it.game.id })
        assertEquals(event, rows[0].games[0].event)
        assertNull(rows[0].games[1].event)
    }

    @Test
    fun `no key asks for no games, and nobody watching asks for none either`() {
        val model = SportsViewModel(links, reader, schedule, scores)
        model.shown()
        coVerify(exactly = 0) { schedule.refresh(any(), any()) }
        model.hidden()
        hasKey.value = true
        model.shown()
        coVerify(timeout = 5_000, exactly = 1) { schedule.refresh(any(), any()) }
        model.hidden()
    }
}
