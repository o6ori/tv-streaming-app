package com.nuvio.tv.ui.screens.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.player.SleepTimer
import com.nuvio.tv.core.player.SleepTimerChoice
import com.nuvio.tv.core.player.SleepTimerPhase
import com.nuvio.tv.core.player.sleepTimerMinutesLeft
import com.nuvio.tv.ui.components.PlayerPanelRow
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.v2.components.NuvioSideSheet

@Composable
internal fun SleepTimerPanel(
    onSelected: (SleepTimerChoice) -> Unit,
    onDismiss: () -> Unit,
    live: Boolean = false,
    timer: SleepTimer = SleepTimer.app
) {
    val current = remember { timer.state.value.choice }
    val secondsLeft = remember {
        when (val phase = timer.phase()) {
            is SleepTimerPhase.Running -> phase.secondsLeft
            is SleepTimerPhase.Warning -> phase.secondsLeft
            else -> null
        }
    }
    val currentFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos { } }
        runCatching { currentFocus.requestFocus() }
    }
    NuvioSideSheet(onDismiss, requestInitialFocus = false) {
        Text(
            stringResource(R.string.sleep_timer_title),
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            modifier = Modifier.padding(bottom = 20.dp)
        )
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // A live stream has no end to stop at.
            SleepTimerChoice.entries.filterNot { live && it == SleepTimerChoice.END_OF_VIDEO }.forEach { choice ->
                val selected = choice == current
                PlayerPanelRow(
                    title = when (choice) {
                        SleepTimerChoice.OFF -> stringResource(R.string.sleep_timer_off)
                        SleepTimerChoice.END_OF_VIDEO -> stringResource(R.string.sleep_timer_end)
                        else -> stringResource(R.string.sleep_timer_minutes, choice.minutes ?: 0)
                    },
                    titleEnd = secondsLeft?.takeIf { selected }?.let {
                        stringResource(R.string.sleep_timer_left, sleepTimerMinutesLeft(it))
                    },
                    selected = selected,
                    onClick = { onSelected(choice) },
                    modifier = if (selected) Modifier.focusRequester(currentFocus) else Modifier
                )
            }
        }
    }
}
