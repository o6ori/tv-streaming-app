package com.nuvio.tv.ui.screens.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ProfilePhotos
import com.nuvio.tv.core.server.PhonePages
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.phonesetup.Line
import com.nuvio.tv.ui.screens.phonesetup.PhoneCodeDialog
import com.nuvio.tv.ui.screens.phonesetup.rememberPhonePage
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.launch

/** The editor's own picture: chosen on a phone, kept on this TV. [selected] is the avatar the editor shows now. */
@Composable
internal fun ProfilePhotoButtons(
    selected: String?,
    keepPhoto: (ByteArray) -> String?,
    onSelected: (String?) -> Unit,
    focusRequester: FocusRequester,
    leftFocusRequester: FocusRequester
) {
    var asking by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(asking) {
        // The remote returns to the button once the code is closed.
        if (asked && !asking) {
            withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
        }
        asked = asking
    }
    val hasPhoto = ProfilePhotos.isPhoto(selected)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(NuvioTheme.spacing.md, androidx.compose.ui.Alignment.CenterHorizontally)) {
        OverlayButton(
            text = stringResource(R.string.profile_photo_phone),
            isPrimary = false,
            modifier = Modifier.focusRequester(focusRequester).focusProperties { start = leftFocusRequester },
            onClick = { asking = true }
        )
        if (hasPhoto) {
            OverlayButton(
                text = stringResource(R.string.profile_photo_remove),
                isPrimary = false,
                onClick = {
                    runCatching { focusRequester.requestFocus() }
                    onSelected(null)
                }
            )
        }
    }
    Text(
        text = stringResource(R.string.profile_photo_stays),
        modifier = Modifier.fillMaxWidth(),
        color = NuvioTheme.colors.TextTertiary,
        fontSize = 12.sp,
        textAlign = TextAlign.Center
    )
    if (asking) {
        val page = rememberPhonePage(
            wanted = true,
            maxBytes = ProfilePhotos.MAX_BYTES,
            page = { context, word -> PhonePages.photo(context, word) },
            onSent = { bytes ->
                val photo = keepPhoto(bytes)
                if (photo != null) scope.launch {
                    onSelected(photo)
                    asking = false
                }
                photo != null
            }
        )
        PhoneCodeDialog(stringResource(R.string.profile_photo_title), page, onDismiss = { asking = false }) {
            Line(stringResource(R.string.profile_photo_stays))
        }
    }
}
