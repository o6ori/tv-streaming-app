package com.nuvio.tv.core.player

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SleepTimerChoice(val minutes: Int?) {
    OFF(null), MIN_15(15), MIN_30(30), MIN_45(45), MIN_60(60), MIN_90(90), END_OF_VIDEO(null)
}

sealed interface SleepTimerPhase {
    /** Off, or waiting for the end of the video. */
    data object Idle : SleepTimerPhase
    data class Running(val secondsLeft: Int) : SleepTimerPhase
    data class Warning(val secondsLeft: Int) : SleepTimerPhase
    data object Due : SleepTimerPhase
}

/** One timer for the whole app, so it runs on when the viewer moves to another film or episode. */
class SleepTimer(private val nowMs: () -> Long) {
    data class State(val choice: SleepTimerChoice = SleepTimerChoice.OFF, val endsAtMs: Long? = null)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val stopsAtEnd: Boolean get() = _state.value.choice == SleepTimerChoice.END_OF_VIDEO

    fun set(choice: SleepTimerChoice) {
        _state.value = State(choice, choice.minutes?.let { nowMs() + it * 60_000L })
    }

    fun phase(): SleepTimerPhase {
        val endsAt = _state.value.endsAtMs ?: return SleepTimerPhase.Idle
        val left = endsAt - nowMs()
        if (left <= 0L) return SleepTimerPhase.Due
        val seconds = ((left + 999L) / 1000L).toInt()
        return if (seconds <= WARNING_SECONDS) SleepTimerPhase.Warning(seconds) else SleepTimerPhase.Running(seconds)
    }

    /** A timer that ran out while nothing played is over, and "end of this video" meant the video before. */
    fun onPlayerOpened() {
        if (stopsAtEnd || phase() == SleepTimerPhase.Due) set(SleepTimerChoice.OFF)
    }

    companion object {
        const val WARNING_SECONDS = 30
        val app = SleepTimer(SystemClock::elapsedRealtime)
    }
}

fun sleepTimerMinutesLeft(secondsLeft: Int): Int = (secondsLeft + 59) / 60
