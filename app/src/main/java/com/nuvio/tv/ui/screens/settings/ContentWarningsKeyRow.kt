package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.server.SetupAnswer
import com.nuvio.tv.core.warnings.rememberContentWarnings
import kotlinx.coroutines.launch

/** The free DoesTheDogDie key; with one, each title's page has a content warnings button. */
@Composable
internal fun ContentWarningsKeyRow() {
    val warnings = rememberContentWarnings() ?: return
    val hasKey by warnings.hasKey.collectAsState()
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }
    SettingsActionRow(
        title = stringResource(R.string.content_warnings_key_title),
        subtitle = stringResource(R.string.content_warnings_key_sub),
        value = if (hasKey) "••••••" else stringResource(R.string.mdblist_not_set),
        onClick = { problem = null; open = true }
    )
    if (open) ServiceKeyDialog(
        title = stringResource(R.string.content_warnings_key_title),
        subtitle = stringResource(problem ?: R.string.content_warnings_key_sub),
        placeholder = stringResource(R.string.setup_web_key),
        current = "",
        checking = checking,
        onSave = { typed ->
            scope.launch {
                checking = true
                val answer = warnings.saveKey(typed)
                checking = false
                problem = when (answer) {
                    SetupAnswer.SAVED -> null.also { open = false }
                    SetupAnswer.UNREACHABLE -> R.string.content_warnings_unreachable
                    else -> R.string.content_warnings_key_refused
                }
            }
        },
        onDismiss = { open = false }
    )
}
