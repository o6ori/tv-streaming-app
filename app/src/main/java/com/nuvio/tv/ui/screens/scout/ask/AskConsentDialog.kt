package com.nuvio.tv.ui.screens.scout.ask

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.scout.ask.AskNeedsOk
import com.nuvio.tv.ui.components.ReadingDialog
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.theme.NuvioTheme

/** Before anything goes to an AI service for the first time: the words that would be sent, all of them. */
@Composable
internal fun AskConsentDialog(ask: AskNeedsOk, onAnswer: (Boolean) -> Unit) {
    ReadingDialog(
        title = stringResource(R.string.scout_consent_title, ask.provider.displayName()),
        subtitle = stringResource(R.string.scout_consent_sub, ask.provider.displayName()),
        onDismiss = { onAnswer(false) },
        width = 720.dp,
        close = stringResource(R.string.action_cancel),
        agree = stringResource(R.string.scout_consent_ok),
        onAgree = { onAnswer(true) }
    ) {
        Text(ask.prompt.user, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary)
        Text(stringResource(R.string.scout_consent_rules), style = MaterialTheme.typography.labelLarge, color = NuvioTheme.colors.TextSecondary)
        Text(ask.prompt.system, style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
    }
}
