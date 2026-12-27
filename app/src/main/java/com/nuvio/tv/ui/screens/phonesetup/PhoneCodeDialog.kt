package com.nuvio.tv.ui.screens.phonesetup

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.server.PhonePageServer
import com.nuvio.tv.core.util.readAppLogoBytes
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

/** Where a phone finds the page; null while it is being opened. */
sealed interface PhonePageState {
    data class Open(val address: String, val code: Bitmap?) : PhonePageState
    data class Closed(val reason: Int) : PhonePageState
}

/** Keeps [page] open for a phone while [wanted] and the app is on the screen. [onSent] runs on a network thread. */
@Composable
fun rememberPhonePage(
    wanted: Boolean,
    maxBytes: Int,
    page: (Context, String) -> String,
    onSent: (ByteArray) -> Boolean
): PhonePageState? {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val sent by rememberUpdatedState(onSent)
    var state by remember { mutableStateOf<PhonePageState?>(null) }
    LaunchedEffect(wanted, owner) {
        if (!wanted) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var server: PhonePageServer? = null
            try {
                state = withContext(Dispatchers.IO) {
                    val ip = DeviceIpAddress.get(context) ?: return@withContext PhonePageState.Closed(R.string.setup_phone_no_network)
                    val started = PhonePageServer.start({ page(context, it) }, { context.readAppLogoBytes() }, maxBytes) { sent(it) }
                        .also { server = it }
                        ?: return@withContext PhonePageState.Closed(R.string.error_server_ports_unavailable)
                    val address = "http://$ip${started.path}"
                    PhonePageState.Open(address, QrCodeGenerator.generate(address, 512))
                }
                awaitCancellation()
            } finally {
                state = null
                withContext(NonCancellable + Dispatchers.IO) { server?.stop() }
            }
        }
    }
    return state
}

/** The code that opens a page on the phone, over the page that asked for it. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PhoneCodeDialog(title: String, state: PhonePageState?, onDismiss: () -> Unit, extra: @Composable () -> Unit = {}) {
    val done = remember { FocusRequester() }
    NuvioDialog(onDismiss = onDismiss, title = title, width = 720.dp, usePlatformDefaultWidth = false) {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { done.requestFocus() }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (state) {
                    // The page opens only with the word in the code, so there is no address to type.
                    is PhonePageState.Open -> Line(stringResource(R.string.setup_phone_step_scan))
                    is PhonePageState.Closed -> Line(stringResource(state.reason))
                    null -> Unit
                }
                extra()
                SettingsGroupCard {
                    SettingsActionRow(stringResource(R.string.setup_phone_done), null, onClick = onDismiss, modifier = Modifier.focusRequester(done))
                }
            }
            Code((state as? PhonePageState.Open)?.code)
        }
    }
}
