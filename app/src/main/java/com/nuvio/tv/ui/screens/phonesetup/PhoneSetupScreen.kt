package com.nuvio.tv.ui.screens.phonesetup

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.link.linkTitle
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.backup.BackupFlow
import com.nuvio.tv.ui.screens.backup.BackupViewModel
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.theme.NuvioTheme

/** One code for the phone. The page behind it lives exactly as long as this screen is in front. */
@Composable
fun PhoneSetupScreen(
    onDone: () -> Unit,
    onPlayLink: (url: String, title: String) -> Unit,
    forgottenPinOf: Int? = null,
    report: Boolean = false,
    viewModel: PhoneSetupViewModel = hiltViewModel(),
    backup: BackupViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val backupState by backup.state.collectAsState()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.open(forgottenPinOf = forgottenPinOf, report = report) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.close() }
    LaunchedEffect(Unit) { backup.offerReceived() }
    LaunchedEffect(state.play) {
        val url = state.play ?: return@LaunchedEffect
        viewModel.played()
        onPlayLink(url, linkTitle(url))
    }
    PhoneSetupContent(state, onDone, forgottenPin = forgottenPinOf != null, report = report)
    BackupFlow(backupState, backup)
}

@Composable
internal fun PhoneSetupContent(state: PhoneSetupUiState, onDone: () -> Unit, forgottenPin: Boolean = false, report: Boolean = false) {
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
            Text(
                stringResource(
                    when {
                        forgottenPin -> R.string.setup_phone_pin_title
                        report -> R.string.report_local_title
                        else -> R.string.setup_phone_title
                    }
                ),
                style = MaterialTheme.typography.headlineMedium,
                color = NuvioTheme.colors.TextPrimary
            )
            if (report) Line(stringResource(R.string.report_local_body))
            if (forgottenPin) Line(stringResource(R.string.setup_phone_pin_body))
            when (state.problem) {
                PhoneSetupProblem.NO_NETWORK -> Line(stringResource(R.string.setup_phone_no_network))
                PhoneSetupProblem.NO_PORT -> Line(stringResource(R.string.setup_phone_no_port))
                null -> {
                    Line(stringResource(R.string.setup_phone_step_scan))
                    Line(stringResource(R.string.setup_phone_step_type))
                    Text(state.address.orEmpty(), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
                    Line(stringResource(R.string.setup_phone_step_close))
                }
            }
            state.news.takeLast(NEWS_SHOWN).forEach { news ->
                Text("✓  " + newsText(news), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
            }
            SettingsGroupCard {
                SettingsActionRow(stringResource(R.string.setup_phone_done), null, onClick = onDone, modifier = Modifier.focusRequester(done))
            }
        }
        Code(state.qr)
    }
}

@Composable
internal fun Code(qr: Bitmap?) {
    Box(Modifier.size(280.dp).background(if (qr == null) Color.Transparent else Color.White, RoundedCornerShape(16.dp)).padding(12.dp)) {
        if (qr != null) {
            Image(qr.asImageBitmap(), contentDescription = stringResource(R.string.cd_qr_code), modifier = Modifier.fillMaxSize())
        }
    }
}

private const val NEWS_SHOWN = 4

@Composable
private fun newsText(news: PhoneNews): String = when (news) {
    is PhoneNews.Service -> stringResource(if (news.paid) R.string.setup_phone_log_service else R.string.setup_phone_log_free, news.name)
    PhoneNews.SportsLink -> stringResource(R.string.setup_phone_log_sports)
    PhoneNews.PinRemoved -> stringResource(R.string.setup_phone_log_pin)
    PhoneNews.ScoresKey -> stringResource(R.string.setup_phone_log_scores)
    PhoneNews.WarningsKey -> stringResource(R.string.setup_phone_log_warnings)
    is PhoneNews.TrackerApp -> stringResource(R.string.setup_phone_log_tracker, news.name)
    PhoneNews.GamesKey -> stringResource(R.string.setup_phone_log_games)
    PhoneNews.TmdbKey -> stringResource(R.string.setup_phone_log_tmdb)
    is PhoneNews.Addon -> stringResource(R.string.setup_phone_log_addon, news.name)
}

@Composable
internal fun Line(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary)
