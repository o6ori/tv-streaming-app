package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

/** One line on what is behind each row of the More page. */
@StringRes
internal fun SettingsCategory.moreExplanation(): Int = when (this) {
    SettingsCategory.SCOUT -> R.string.settings_more_scout
    SettingsCategory.TRACKING -> R.string.settings_more_tracking
    SettingsCategory.ADVANCED -> R.string.settings_more_advanced
    SettingsCategory.BACKUP -> R.string.settings_more_backup
    SettingsCategory.REPORT -> R.string.settings_more_report
    SettingsCategory.ABOUT -> R.string.settings_more_about
    SettingsCategory.DEBUG -> R.string.settings_more_debug
    else -> error("$name has its own place in the menu")
}

internal fun moreRowTag(category: SettingsCategory): String = "settings_more_${category.name.lowercase()}"

/** The menu's last page: everything that is not needed day to day. Back from one of them lands on its row again. */
@Composable
internal fun MoreSettingsContent(
    pages: List<SettingsCategory>,
    returnTo: SettingsCategory?,
    onOpen: (SettingsCategory) -> Unit,
    initialFocusRequester: FocusRequester?
) {
    val entry = returnTo?.takeIf { it in pages } ?: pages.firstOrNull()
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.settings_more),
            subtitle = stringResource(R.string.settings_more_subtitle)
        )
        SettingsGroupCard(modifier = Modifier.fillMaxSize()) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                items(pages, key = { it.name }) { category ->
                    val spec = settingsSectionSpec(category)
                    SettingsActionRow(
                        title = spec.title,
                        subtitle = stringResource(category.moreExplanation()),
                        leadingIcon = spec.icon,
                        leadingRawIconRes = spec.rawIconRes,
                        onClick = { onOpen(category) },
                        modifier = Modifier
                            .testTag(moreRowTag(category))
                            .then(
                                if (category == entry && initialFocusRequester != null) {
                                    Modifier.focusRequester(initialFocusRequester)
                                } else {
                                    Modifier
                                }
                            )
                    )
                }
            }
        }
    }
}
