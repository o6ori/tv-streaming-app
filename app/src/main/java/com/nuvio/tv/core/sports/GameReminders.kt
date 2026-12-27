package com.nuvio.tv.core.sports

import com.nuvio.tv.core.calendar.CalendarReminderCenter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val BEFORE_MS = 10 * 60_000L
private const val AFTER_MS = 30 * 60_000L

/** Games of followed teams that start within ten minutes or just did, and that have not been [told] at that time. */
internal fun dueGames(games: List<ScheduledGame>, choices: ScoreChoices, told: Set<Pair<String, Long>>, now: Long): List<ScheduledGame> =
    games.filter { game ->
        choices.follows(game) && (game.phase == GamePhase.COMING || game.phase == GamePhase.ON) &&
            now >= game.startsAt - BEFORE_MS && now <= game.startsAt + AFTER_MS && (game.id to game.startsAt) !in told
    }.sortedBy { it.startsAt }

/** Says in the corner that a followed team is about to play, while the app is open and nothing plays. */
@Singleton
class GameReminders internal constructor(
    private val schedule: SportsSchedule,
    private val settings: ScoreSettings,
    /** Whether a message may show now: nothing plays and nothing covers the app. */
    private val free: StateFlow<Boolean>,
    private val scope: CoroutineScope,
    private val now: () -> Long
) {
    @Inject
    constructor(schedule: SportsSchedule, settings: ScoreSettings, calendar: CalendarReminderCenter) : this(
        schedule, settings, calendar.free, CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)), System::currentTimeMillis
    )

    private val _message = MutableStateFlow<ScheduledGame?>(null)
    val message: StateFlow<ScheduledGame?> = _message.asStateFlow()
    private val told = mutableSetOf<Pair<String, Long>>()
    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            free.collectLatest { free ->
                _message.value = null
                while (free) {
                    delay(LOOK_EVERY_MS)
                    look()
                }
            }
        }
    }

    private suspend fun look() {
        if (settings.choices.value.teams.isEmpty() || !settings.hasKey.value) return
        schedule.refresh(onlyFollowedTeams = true)
        val game = dueGames(schedule.state.value.games, settings.choices.value, told, now()).firstOrNull() ?: return
        told += game.id to game.startsAt
        _message.value = game
        delay(SHOWN_MS)
        _message.value = null
    }

    internal companion object {
        const val LOOK_EVERY_MS = 20_000L
        const val SHOWN_MS = 8_000L
    }
}
