package com.nuvio.tv.ui.components

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.launch

/**
 * Something to read. The focus stays on the buttons; up and down move the text, [footer] always stays in sight.
 * With [onAgree] it asks for an answer: [agree] beside [close].
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ReadingDialog(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    footer: String? = null,
    width: Dp = 620.dp,
    close: String = stringResource(R.string.action_close),
    agree: String? = null,
    onAgree: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    val first = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    NuvioDialog(onDismiss = onDismiss, title = title, subtitle = subtitle, width = width, usePlatformDefaultWidth = false) {
        Column(
            modifier = Modifier.weight(1f, fill = false).onPreviewKeyEvent { event ->
                val step = scroll.viewportSize * 0.6f
                val by = when (event.key) {
                    Key.DirectionDown -> if (scroll.canScrollForward) step else return@onPreviewKeyEvent false
                    Key.DirectionUp -> if (scroll.canScrollBackward) -step else return@onPreviewKeyEvent false
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(by) }
                true
            },
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content
            )
            if (footer != null) {
                Text(footer, style = MaterialTheme.typography.labelMedium, color = NuvioTheme.colors.TextTertiary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                if (agree != null) SettingsDialogActionButton(
                    text = agree,
                    onClick = onAgree,
                    primary = true,
                    modifier = Modifier.weight(1f).focusRequester(first)
                )
                SettingsDialogActionButton(
                    text = close,
                    onClick = onDismiss,
                    primary = agree == null,
                    modifier = Modifier.weight(1f).then(if (agree == null) Modifier.focusRequester(first) else Modifier)
                )
            }
        }
    }
}
