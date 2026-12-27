package com.nuvio.tv.ui.screens.ambient

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionRow

private val PHONE_PAGES = setOf(Screen.PhoneSetup.route, Screen.PhoneReport.route, Screen.PhoneRemote.route)

/** Whether ambient mode may start on [route]: never over something that plays or that waits for a phone. */
internal fun ambientMayStart(route: String?, playerOpen: Boolean, playing: Boolean, trailer: Boolean, choosingProfile: Boolean): Boolean =
    !playerOpen && !playing && !trailer && !choosingProfile && route !in PHONE_PAGES

/** The first time the app wakes from its plain dimming, it asks once whether to show pictures there instead. */
@Composable
fun AmbientSuggestion(dimmed: Boolean, allowed: Boolean, viewModel: AmbientModeViewModel = hiltViewModel()) {
    val wanted by viewModel.suggest.collectAsStateWithLifecycle()
    var wasDimmed by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(dimmed) {
        if (dimmed) wasDimmed = true
        else if (wasDimmed) {
            wasDimmed = false
            open = wanted && allowed
        }
    }
    if (!open) return
    fun answer(turnOn: Boolean) {
        open = false
        viewModel.answerSuggestion(turnOn)
    }
    val yes = remember { FocusRequester() }
    LaunchedEffect(Unit) { yes.requestFocusAfterFrames() }
    NuvioDialog(
        onDismiss = { answer(false) },
        title = stringResource(R.string.ambient_mode_suggest_title),
        subtitle = stringResource(R.string.ambient_mode_suggest_body)
    ) {
        SettingsDialogActionRow {
            SettingsDialogActionButton(text = stringResource(R.string.ambient_mode_suggest_no), onClick = { answer(false) })
            SettingsDialogActionButton(
                text = stringResource(R.string.ambient_mode_suggest_yes),
                onClick = { answer(true) },
                primary = true,
                modifier = Modifier.focusRequester(yes)
            )
        }
    }
}
