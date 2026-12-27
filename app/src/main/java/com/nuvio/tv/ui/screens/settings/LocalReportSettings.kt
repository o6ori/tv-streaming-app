package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

/** Reporting a problem without anywhere to send it: the phone shows the report, and the person passes it on. */
@Composable
internal fun LocalReportSettingsContent(
    onShowOnPhone: () -> Unit,
    initialFocusRequester: FocusRequester?,
    viewModel: ReportProblemSettingsViewModel = hiltViewModel()
) {
    val recorderEnabled by viewModel.recorderEnabled.collectAsStateWithLifecycle()
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SettingsDetailHeader(
            title = stringResource(R.string.report_panel_title),
            subtitle = stringResource(R.string.report_local_body)
        )
        SettingsGroupCard {
            SettingsActionRow(
                title = stringResource(R.string.report_local_title),
                subtitle = stringResource(R.string.report_local_sub),
                onClick = onShowOnPhone,
                modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
            )
            SettingsToggleRow(
                title = stringResource(R.string.report_recorder_title),
                subtitle = stringResource(R.string.report_local_recorder_sub),
                checked = recorderEnabled,
                onToggle = { viewModel.setRecorderEnabled(!recorderEnabled) }
            )
        }
    }
}
