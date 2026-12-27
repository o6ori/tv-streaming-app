package com.nuvio.tv.ui.screens.settings

internal enum class SettingsRailGroup {
    FIND,
    YOU,
    LOOK,
    WATCH,
    SERVICES,
    SYSTEM
}

internal enum class SettingsCategory(val group: SettingsRailGroup) {
    SEARCH(SettingsRailGroup.FIND),
    ACCOUNT(SettingsRailGroup.YOU),
    PROFILES(SettingsRailGroup.YOU),
    APPEARANCE(SettingsRailGroup.LOOK),
    LAYOUT(SettingsRailGroup.LOOK),
    CONTENT_DISCOVERY(SettingsRailGroup.WATCH),
    PLAYBACK(SettingsRailGroup.WATCH),
    SCOUT(SettingsRailGroup.WATCH),
    INTEGRATION(SettingsRailGroup.SERVICES),
    TRACKING(SettingsRailGroup.SERVICES),
    /** The menu's last entry: a page listing everything that is not needed day to day. */
    MORE(SettingsRailGroup.SYSTEM),
    ADVANCED(SettingsRailGroup.SYSTEM),
    BACKUP(SettingsRailGroup.SYSTEM),
    REPORT(SettingsRailGroup.SYSTEM),
    ABOUT(SettingsRailGroup.SYSTEM),
    DEBUG(SettingsRailGroup.SYSTEM),
    EXPERIENCE(SettingsRailGroup.SYSTEM)
}

internal fun visibleSettingsCategories(
    isPrimaryProfile: Boolean,
    isEssentialMode: Boolean,
    isDebugBuild: Boolean,
    reportsAvailable: Boolean = false
): List<SettingsCategory> = SettingsCategory.entries.filter { category ->
    when (category) {
        SettingsCategory.ACCOUNT -> com.nuvio.tv.core.build.AppScope.CLOUD_ACCOUNT && isPrimaryProfile
        SettingsCategory.PROFILES,
        SettingsCategory.BACKUP -> isPrimaryProfile
        SettingsCategory.DEBUG -> isDebugBuild && !isEssentialMode
        SettingsCategory.EXPERIENCE,
        SettingsCategory.MORE -> false
        SettingsCategory.SCOUT -> com.nuvio.tv.domain.model.ScoutFeature.available
        SettingsCategory.REPORT -> reportsAvailable
        else -> true
    }
}

internal fun List<SettingsCategory>.startsNewGroup(index: Int): Boolean =
    index > 0 && this[index - 1].group != this[index].group

/** Opened from the More page, so the menu itself stays short enough to see at once. */
internal val SettingsCategory.behindMore: Boolean
    get() = when (this) {
        SettingsCategory.SCOUT,
        SettingsCategory.TRACKING,
        SettingsCategory.ADVANCED,
        SettingsCategory.BACKUP,
        SettingsCategory.REPORT,
        SettingsCategory.ABOUT,
        SettingsCategory.DEBUG -> true
        else -> false
    }

/** The menu entry that is lit while this category's page is open. */
internal val SettingsCategory.inMenu: SettingsCategory
    get() = if (behindMore) SettingsCategory.MORE else this

/** What the menu shows of [visibleSettingsCategories]. */
internal fun List<SettingsCategory>.menuEntries(): List<SettingsCategory> =
    filterNot { it.behindMore } + if (any { it.behindMore }) listOf(SettingsCategory.MORE) else emptyList()
