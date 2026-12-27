package com.nuvio.tv.core.sports

import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GameRemindersTest {
    private val minute = 60_000L
    private val start = 1_800_000_000_000L
    private val mine = SportsTeam("nfl:1", "Bengals", "Bengals", null)
    private val other = SportsTeam("nfl:2", "Steelers", "Steelers", null)
    private val game = ScheduledGame("g", "nfl", mine, other, start, GamePhase.COMING, null, null)
    private val choices = ScoreChoices(teams = mapOf(mine.key to mine.name))

    private fun due(at: Long, game: ScheduledGame = this.game, choices: ScoreChoices = this.choices, told: Set<Pair<String, Long>> = emptySet()) =
        dueGames(listOf(game), choices, told, at)

    @Test
    fun `from ten minutes before until half an hour in`() {
        assertTrue(due(start - 10 * minute - 1).isEmpty())
        assertEquals(1, due(start - 10 * minute).size)
        assertEquals(1, due(start + 30 * minute).size)
        assertTrue(due(start + 30 * minute + 1).isEmpty())
    }

    @Test
    fun `only followed teams, once, also when both are followed`() {
        assertTrue(due(start, choices = ScoreChoices()).isEmpty())
        assertEquals(1, due(start, choices = ScoreChoices(teams = mapOf(mine.key to "a", other.key to "b"))).size)
        assertTrue(due(start, told = setOf("g" to start)).isEmpty())
        assertTrue(due(start, game = game.copy(phase = GamePhase.OFF)).isEmpty())
    }

    @Test
    fun `a moved start moves the message`() {
        val later = game.copy(startsAt = start + 60 * minute)
        assertTrue(due(start, later, told = setOf("g" to start)).isEmpty())
        assertEquals(1, due(start + 55 * minute, later, told = setOf("g" to start)).size)
    }

    @Test
    fun `it waits for a film to end, and shows for eight seconds`() = runTest {
        val free = MutableStateFlow(false)
        val schedule = mockk<SportsSchedule>(relaxed = true) { every { state } returns MutableStateFlow(ScheduleState(listOf(game))) }
        val settings = mockk<ScoreSettings> {
            every { choices } returns MutableStateFlow(this@GameRemindersTest.choices)
            every { hasKey } returns MutableStateFlow(true)
        }
        val reminders = GameReminders(schedule, settings, free, backgroundScope) { start }
        reminders.start()
        advanceTimeBy(5 * minute)
        assertNull(reminders.message.value)
        free.value = true
        advanceTimeBy(GameReminders.LOOK_EVERY_MS + 1)
        assertEquals(game, reminders.message.value)
        advanceTimeBy(GameReminders.SHOWN_MS + 1)
        assertNull(reminders.message.value)
        advanceTimeBy(5 * minute)
        assertNull(reminders.message.value)
        runCurrent()
    }
}
