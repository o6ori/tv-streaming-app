package com.nuvio.tv.ui.v2.navigation

import com.nuvio.tv.DrawerItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TopMenuModelTest {
    private fun item(route: String) = DrawerItem(route = route, label = route)
    private val items = listOf("home", "search", "library", "settings").map(::item)

    @Test
    fun searchAndSettingsStandApartAndTheWordsKeepTheirOrder() {
        val menu = TopMenuModel.of(items, "settings", "search")
        assertEquals("search", menu.search?.route)
        assertEquals(listOf("home", "library"), menu.words.map { it.route })
        assertEquals("settings", menu.settings?.route)
    }

    @Test
    fun aMenuWithoutSettingsHasNone() {
        assertNull(TopMenuModel.of(items.dropLast(1), "settings", "search").settings)
    }

    @Test
    fun upLandsOnTheOpenPageElseTheFirst() {
        val routes = items.map { it.route }
        assertEquals("search", topMenuEntryRoute(routes, "search"))
        assertEquals("home", topMenuEntryRoute(routes, "gone"))
        assertNull(topMenuEntryRoute(emptyList(), null))
    }
}
