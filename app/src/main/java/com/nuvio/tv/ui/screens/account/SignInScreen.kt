package com.nuvio.tv.ui.screens.account

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.backup.BackupFlow
import com.nuvio.tv.ui.screens.backup.BackupPhoneOverlay
import com.nuvio.tv.ui.screens.backup.BackupViewModel
import com.nuvio.tv.ui.screens.backup.ReturnFocusWhenClosed
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.v2.components.arcInset

internal object SignInTags {
    const val NEW_CODE = "sign_in_new_code"
    const val RESTORE = "sign_in_restore"
    const val WITHOUT = "sign_in_without"
}

/** What the page shows. [code] is null until the server has given one. */
internal data class SignInPage(
    val code: String? = null,
    val address: String? = null,
    val picture: ImageBitmap? = null,
    val problem: String? = null,
    val outOfReach: Boolean = false,
    val finishing: Boolean = false
)

/**
 * Signing in with the phone: it opens the page behind the code, the person signs in there with a code by email, and
 * this TV follows. Nothing is typed on the TV.
 */
@Composable
fun SignInScreen(
    onBack: () -> Unit,
    joining: Boolean = false,
    /** Only for the start of the app: a TV that cannot reach the server may go in this once. */
    onWithoutThisTime: (() -> Unit)? = null,
    viewModel: AccountViewModel = hiltViewModel(),
    backup: BackupViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val backupState by backup.state.collectAsStateWithLifecycle()
    val restore = remember { FocusRequester() }
    ReturnFocusWhenClosed(backupState, restore)
    BackHandler(onBack = onBack)
    DisposableEffect(Unit) { onDispose { viewModel.clearQrLoginSession() } }

    val signedOut = state.authState is AuthState.SignedOut
    LaunchedEffect(signedOut, state.qrLoginCode, state.isLoading, state.error) {
        if (signedOut && state.qrLoginCode == null && !state.isLoading && state.error == null) viewModel.startQrLogin()
    }

    val picture = remember(state.qrLoginBitmap) { state.qrLoginBitmap?.asImageBitmap() }
    Box(Modifier.fillMaxSize()) {
        SignInContent(
            page = SignInPage(
                code = state.qrLoginUserCode,
                address = state.qrLoginVerificationUri,
                picture = picture,
                problem = state.error,
                outOfReach = state.serverOutOfReach,
                finishing = joining || !signedOut || state.qrLoginApproved
            ),
            onNewCode = viewModel::startQrLogin,
            onRestore = if (onWithoutThisTime != null) backup::openWhereFrom else null,
            onWithoutThisTime = onWithoutThisTime,
            restoreFocus = restore
        )
        BackupPhoneOverlay(backupState, backup)
    }
    BackupFlow(backupState, backup)
}

@Composable
internal fun SignInContent(
    page: SignInPage,
    onNewCode: () -> Unit,
    onRestore: (() -> Unit)?,
    onWithoutThisTime: (() -> Unit)?,
    restoreFocus: FocusRequester = remember { FocusRequester() }
) {
    val main = remember { FocusRequester() }
    LaunchedEffect(page.finishing) {
        if (page.finishing) return@LaunchedEffect
        withFrameNanos { }
        runCatching { main.requestFocus() }
    }
    Row(
        modifier = Modifier.fillMaxSize().background(NuvioTheme.colors.Background).padding(horizontal = 64.dp, vertical = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(64.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(
                painterResource(R.drawable.app_logo_wordmark), stringResource(R.string.app_name),
                Modifier.padding(bottom = 26.dp).height(56.dp)
            )
            Text(
                stringResource(if (page.finishing) R.string.sign_in_finishing else R.string.sign_in_title),
                style = MaterialTheme.typography.headlineMedium,
                color = NuvioTheme.colors.TextPrimary
            )
            Text(
                stringResource(if (page.finishing) R.string.sign_in_finishing_body else R.string.sign_in_body),
                style = MaterialTheme.typography.bodyLarge,
                color = NuvioTheme.colors.TextSecondary
            )
            if (!page.finishing) {
                SettingsGroupCard {
                    SettingsActionRow(
                        stringResource(if (page.problem != null) R.string.sign_in_again else R.string.sign_in_new_code), null,
                        onClick = onNewCode, trailingIcon = null,
                        modifier = Modifier.focusRequester(main).testTag(SignInTags.NEW_CODE)
                    )
                    if (onRestore != null) {
                        SettingsActionRow(
                            stringResource(R.string.backup_signin_button), null, onClick = onRestore, trailingIcon = null,
                            modifier = Modifier.focusRequester(restoreFocus).testTag(SignInTags.RESTORE)
                        )
                    }
                    if (page.outOfReach && onWithoutThisTime != null) {
                        SettingsActionRow(
                            stringResource(R.string.sign_in_without), stringResource(R.string.sign_in_without_body),
                            onClick = onWithoutThisTime, trailingIcon = null, modifier = Modifier.testTag(SignInTags.WITHOUT)
                        )
                    }
                }
            }
        }
        if (!page.finishing) CodeForThePhone(page)
    }
}

@Composable
private fun CodeForThePhone(page: SignInPage) {
    Column(
        modifier = Modifier.width(320.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (page.problem != null) {
            Line(page.problem, NuvioTheme.colors.TextPrimary, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            return@Column
        }
        Line(stringResource(R.string.sign_in_scan), NuvioTheme.colors.TextPrimary)
        val described = stringResource(R.string.cd_qr_login)
        Box(
            Modifier.size(216.dp).then(
                if (page.picture != null) Modifier.background(Color.White, RoundedCornerShape(6.dp))
                else Modifier.arcInset(RoundedCornerShape(6.dp), NuvioTheme.colors.BackgroundCard)
            ).padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            if (page.picture != null) Image(page.picture, described, Modifier.fillMaxSize())
            else Line(stringResource(R.string.sign_in_preparing), NuvioTheme.colors.TextSecondary)
        }
        if (page.code != null && page.address != null) {
            Line(stringResource(R.string.sign_in_or_type, plainAddress(page.address)), NuvioTheme.colors.TextSecondary)
            val spoken = page.code.toList().joinToString(" ")
            Text(
                spacedCode(page.code),
                modifier = Modifier.semantics { contentDescription = spoken },
                style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 3.sp),
                fontWeight = FontWeight.SemiBold,
                color = NuvioTheme.colors.TextPrimary
            )
        }
    }
}

@Composable
private fun Line(text: String, color: Color, modifier: Modifier = Modifier) = Text(
    text, modifier = modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, color = color, textAlign = TextAlign.Center
)

internal fun spacedCode(code: String): String = code.chunked(4).joinToString(" ")

internal fun plainAddress(address: String): String = address.removePrefix("https://").removePrefix("http://").trimEnd('/')
