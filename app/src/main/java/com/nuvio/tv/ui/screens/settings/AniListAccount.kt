package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.data.anilist.AniListAccount
import com.nuvio.tv.data.anilist.AniListAuth
import com.nuvio.tv.ui.components.NuvioDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AniListViewModel @Inject constructor(private val auth: AniListAuth) : ViewModel() {
    val account: StateFlow<AniListAccount> = auth.state

    fun signOut() {
        viewModelScope.launch(Dispatchers.IO) { auth.signOut() }
    }
}

/** The token is pasted on the phone page, so here is only who is signed in, or how to. */
@Composable
internal fun AniListAccountDialog(account: AniListAccount, onDisconnect: () -> Unit, onDismiss: () -> Unit) {
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.anilist_name),
        subtitle = when {
            account.isSignedIn -> stringResource(R.string.anilist_connected_as, account.name) + "\n" + stringResource(R.string.anilist_connected_description)
            account.ended -> stringResource(R.string.anilist_sign_in_ended)
            else -> stringResource(R.string.anilist_how_to_connect)
        },
        width = 640.dp,
        suppressFirstKeyUp = false
    ) {
        SettingsDialogActionRow {
            if (account.isSignedIn) SettingsDialogActionButton(text = stringResource(R.string.trakt_disconnect), onClick = onDisconnect)
            SettingsDialogActionButton(text = stringResource(R.string.action_close), onClick = onDismiss, primary = true)
        }
    }
}
