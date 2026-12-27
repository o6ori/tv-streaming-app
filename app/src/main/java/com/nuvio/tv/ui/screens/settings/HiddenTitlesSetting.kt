package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.data.local.hiddenTitlesOrNull
import com.nuvio.tv.data.local.rememberHiddenTitles
import com.nuvio.tv.domain.model.HiddenTitle

/** The titles this profile has hidden, each brought back by selecting it. */
@Composable
internal fun HiddenTitlesSetting() {
    val context = LocalContext.current
    val store = remember(context) { hiddenTitlesOrNull(context) }
    val titles = rememberHiddenTitles()?.titles.orEmpty()
    var dialogOpen by remember { mutableStateOf(false) }

    SettingsActionRow(
        title = stringResource(R.string.hidden_titles_setting),
        subtitle = stringResource(R.string.hidden_titles_setting_sub),
        value = if (titles.isEmpty()) stringResource(R.string.hidden_titles_none) else titles.size.toString(),
        onClick = { dialogOpen = true }
    )

    if (!dialogOpen) return
    val movie = stringResource(R.string.type_movie)
    val show = stringResource(R.string.type_series)
    SettingsSingleChoiceDialog<HiddenTitle?>(
        title = stringResource(R.string.hidden_titles_dialog_title),
        subtitle = stringResource(if (titles.isEmpty()) R.string.hidden_titles_dialog_empty else R.string.hidden_titles_dialog_sub),
        options = titles.map { SettingsPickerOption<HiddenTitle?>(it, it.name, if (it.series) show else movie) }
            .ifEmpty { listOf(SettingsPickerOption<HiddenTitle?>(null, stringResource(R.string.action_close))) },
        selectedValue = titles.firstOrNull(),
        onOptionSelected = { title ->
            if (title != null) store?.show(title)
            if (title == null || titles.size <= 1) dialogOpen = false
        },
        onDismiss = { dialogOpen = false },
        width = 460.dp,
        maxHeight = 400.dp
    )
}
