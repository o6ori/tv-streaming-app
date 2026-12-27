package com.nuvio.tv.ui.screens.phonesetup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.server.rememberPhoneRemote
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.theme.NuvioTheme

/** The code that makes a phone a remote. Without a phone that used it, nothing listens once this page is closed. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PhoneRemoteScreen(onDone: () -> Unit) {
    val remote = rememberPhoneRemote() ?: return
    val context = LocalContext.current
    val paired by remote.paired.collectAsState()
    var address by remember { mutableStateOf<String?>(null) }
    fun show(path: String?) {
        address = path?.let { found -> DeviceIpAddress.get(context)?.let { "http://$it$found" } }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { show(remote.showCode()) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { remote.hideCode() }
    val done = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { done.requestFocus() }
    }
    Row(
        modifier = Modifier.fillMaxSize().background(NuvioTheme.colors.Background).padding(horizontal = 64.dp, vertical = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.remote_title), style = MaterialTheme.typography.headlineMedium, color = NuvioTheme.colors.TextPrimary)
            val shown = address
            if (shown == null) Line(stringResource(R.string.setup_phone_no_network))
            else {
                Line(stringResource(R.string.setup_phone_step_scan))
                Line(stringResource(R.string.remote_step_use))
                Text(shown, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
                Line(stringResource(R.string.remote_step_stays))
            }
            if (paired) Text("✓  " + stringResource(R.string.remote_connected), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
            SettingsGroupCard {
                SettingsActionRow(stringResource(R.string.setup_phone_done), null, onClick = onDone, modifier = Modifier.focusRequester(done))
                SettingsActionRow(
                    stringResource(R.string.remote_disconnect),
                    stringResource(R.string.remote_disconnect_sub),
                    onClick = {
                        remote.disconnect()
                        show(remote.path())
                    },
                    enabled = paired
                )
            }
        }
        Code(remember(address) { address?.let { QrCodeGenerator.generate(it, 512) } })
    }
}
