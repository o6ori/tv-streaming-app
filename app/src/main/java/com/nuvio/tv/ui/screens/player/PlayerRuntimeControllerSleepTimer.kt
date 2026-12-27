package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.player.SleepTimer
import com.nuvio.tv.core.player.SleepTimerChoice
import com.nuvio.tv.core.player.SleepTimerPhase
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun PlayerRuntimeController.observeSleepTimer() {
    SleepTimer.app.onPlayerOpened()
    scope.launch {
        SleepTimer.app.state.collectLatest { timer ->
            showSleepWarning(null)
            if (timer.endsAtMs == null) return@collectLatest
            while (true) {
                when (val phase = SleepTimer.app.phase()) {
                    is SleepTimerPhase.Running ->
                        delay((phase.secondsLeft - SleepTimer.WARNING_SECONDS).coerceAtLeast(1) * 1_000L)
                    is SleepTimerPhase.Warning -> {
                        showSleepWarning(phase.secondsLeft)
                        delay(1_000L)
                    }
                    SleepTimerPhase.Due -> {
                        SleepTimer.app.set(SleepTimerChoice.OFF)
                        stopForSleep()
                        return@collectLatest
                    }
                    SleepTimerPhase.Idle -> return@collectLatest
                }
            }
        }
    }
}

private fun PlayerRuntimeController.showSleepWarning(secondsLeft: Int?) {
    if (_uiState.value.sleepTimerWarningSec != secondsLeft) {
        _uiState.update { it.copy(sleepTimerWarningSec = secondsLeft) }
    }
}

/** Leaves the player the way "Still watching?" does, so the spot is saved and the screen can go dark. */
internal fun PlayerRuntimeController.stopForSleep() {
    nextEpisodeAutoPlayJob?.cancel()
    nextEpisodeAutoPlayJob = null
    partyBridge?.leaveForSleep()
    pauseForStillWatchingPrompt()
    _uiState.update {
        it.copy(postPlayMode = null, sleepTimerWarningSec = null, pendingExitReason = PlayerExitReason.SleepTimer)
    }
}

/** The video ended and the timer was set to stop there. True when it did. */
internal fun PlayerRuntimeController.stopAtEndForSleep(): Boolean {
    if (!SleepTimer.app.stopsAtEnd) return false
    SleepTimer.app.set(SleepTimerChoice.OFF)
    stopForSleep()
    return true
}
