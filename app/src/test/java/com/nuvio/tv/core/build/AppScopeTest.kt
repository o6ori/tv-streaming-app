package com.nuvio.tv.core.build

import com.nuvio.tv.core.calendar.CalendarSettings
import com.nuvio.tv.core.calendar.inScope as withinApp
import com.nuvio.tv.core.usenet.BuiltInUsenet
import com.nuvio.tv.data.local.PlayerControlAction
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.ui.screens.settings.LayoutSection
import com.nuvio.tv.ui.screens.settings.PlaybackSection
import com.nuvio.tv.ui.screens.settings.SETTINGS_SEARCH_ENTRIES
import com.nuvio.tv.ui.screens.settings.SettingsCategory
import com.nuvio.tv.ui.screens.settings.inScope
import com.nuvio.tv.ui.screens.settings.visiblePlaybackSections
import com.nuvio.tv.ui.screens.settings.visibleSettingsCategories
import com.nuvio.tv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppScopeTest {
    @Test
    fun whatTheAppDoesWithoutHasNoWayIn() {
        assertFalse(BuiltInUsenet.available)
        assertFalse(PlaybackSection.P2P in visiblePlaybackSections(PlayerSettings()))
    }

    @Test
    fun watchPartiesAreOfferedAndStayOutOfTheAccountService() {
        assertTrue(PlayerControlAction.WATCH_PARTY in PlayerControlAction.offered())
        assertTrue(SETTINGS_SEARCH_ENTRIES.any { it.title == R.string.party_title && it.inScope() })
    }

    @Test
    fun accountsCarryNeitherKeysNorPins() {
        assertTrue(AppScope.CLOUD_ACCOUNT)
        assertTrue(SettingsCategory.ACCOUNT in visibleSettingsCategories(true, false, true))
        assertFalse(AppScope.ACCOUNT_KEYS)
        assertFalse(AppScope.ACCOUNT_PINS)
        assertFalse(AppScope.ACCOUNT_EXTRAS)
    }

    @Test
    fun settingsSearchNeverOffersWhatIsLeftOut() {
        val found = SETTINGS_SEARCH_ENTRIES.filter { it.inScope() }
        assertFalse(found.any { it.playback == PlaybackSection.P2P })
        assertFalse(found.any { it.title == R.string.settings_media_servers || it.title == R.string.plugin_title })
    }

    @Test
    fun `the Calendar is gone from the settings, the search in them and the saved choices`() {
        assertFalse(AppScope.CALENDAR)
        assertTrue(SETTINGS_SEARCH_ENTRIES.filter { it.inScope() }.none {
            it.layout == LayoutSection.CALENDAR || it.title == R.string.calendar_setting_coming_up
        })
        val saved = CalendarSettings(comingUpRow = true, bellOn = setOf("a")).withinApp()
        assertFalse(saved.menuVisible || saved.comingUpRow || saved.cornerMessage)
        assertEquals(emptySet<String>(), saved.bellOn)
    }
}
