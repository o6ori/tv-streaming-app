package com.nuvio.tv.ui.v2.navigation

import com.nuvio.tv.DrawerItem

/** The top menu's parts: Search as an icon, the pages as plain words in the middle, and Settings beside the clock. */
data class TopMenuModel(val search: DrawerItem?, val words: List<DrawerItem>, val settings: DrawerItem?) {
    companion object {
        fun of(items: List<DrawerItem>, settingsRoute: String, searchRoute: String): TopMenuModel = TopMenuModel(
            search = items.firstOrNull { it.route == searchRoute },
            words = items.filter { it.route != settingsRoute && it.route != searchRoute },
            settings = items.firstOrNull { it.route == settingsRoute }
        )
    }
}

/** Where Up from the page lands: the open page's item, else the first. */
fun topMenuEntryRoute(routes: List<String>, selected: String?): String? =
    selected?.takeIf { it in routes } ?: routes.firstOrNull()
