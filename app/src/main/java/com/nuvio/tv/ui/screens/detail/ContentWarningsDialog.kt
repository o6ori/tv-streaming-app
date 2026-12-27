package com.nuvio.tv.ui.screens.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.warnings.ContentWarningsAnswer
import com.nuvio.tv.ui.components.ReadingDialog
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.theme.NuvioTheme

/** What viewers warn about. It can give the story away, so it is asked for and shown only on the viewer's own press. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ContentWarningsDialog(title: String, ask: suspend () -> ContentWarningsAnswer, onDismiss: () -> Unit) {
    var answer by remember { mutableStateOf<ContentWarningsAnswer?>(null) }
    LaunchedEffect(Unit) { answer = ask() }
    ReadingDialog(
        title = stringResource(R.string.content_warnings_title),
        subtitle = title,
        // The service asks for these exact words on every screen that shows its answers.
        footer = "Powered by DoesTheDogDie.com",
        onDismiss = onDismiss
    ) {
        val known = answer as? ContentWarningsAnswer.Known
        known?.warnings?.forEach { warning ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = warning.topic.replaceFirstChar(Char::uppercase),
                    modifier = Modifier.weight(1f).padding(end = 16.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = NuvioTheme.colors.TextPrimary
                )
                Text(
                    text = pluralStringResource(R.plurals.content_warnings_votes, warning.yes + warning.no, warning.yes, warning.yes + warning.no),
                    style = MaterialTheme.typography.labelMedium,
                    color = NuvioTheme.colors.TextSecondary
                )
            }
        }
        val line = when (answer) {
            null -> R.string.content_warnings_loading
            is ContentWarningsAnswer.Known -> if (known?.warnings?.isEmpty() == true) R.string.content_warnings_none else null
            ContentWarningsAnswer.TooMany -> R.string.content_warnings_too_many
            ContentWarningsAnswer.KeyRefused -> R.string.content_warnings_key_refused
            ContentWarningsAnswer.Unreachable -> R.string.content_warnings_unreachable
        }
        if (line != null) Text(stringResource(line), style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary)
    }
}
