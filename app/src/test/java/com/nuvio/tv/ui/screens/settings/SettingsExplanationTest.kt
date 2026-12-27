package com.nuvio.tv.ui.screens.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every setting says in one line what it does, in its row and in Settings search. */
class SettingsExplanationTest {
    private val settings = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        .resolve("com/nuvio/tv/ui/screens/settings")

    /** Rows that are a button or a value rather than a setting, or that stand in a list under their own explanation. */
    private val withoutExplanation = mapOf(
        "DeviceAssessmentScreen.kt" to "buttons of the TV check",
        "FormatCheckScreen.kt" to "buttons of the format check",
        "MediaServerSettingsScreen.kt" to "one server's own page, which this app leaves out",
        "MyReports.kt" to "steps of a report already sent",
        "UsenetFilterDialogs.kt" to "entries of a sort order",
        "UsenetSourcesCard.kt" to "buttons inside one source's own dialog",
        "UsenetStatsCard.kt" to "picks which numbers are shown",
        "ProxySettingsGroup.kt" to "the address and kind of the proxy, under the group's own explanation",
        "SettingsSearchContent.kt" to "search results carry their own explanation"
    )
    private val buttons = setOf(
        "audio_night_schedule_level", "audio_night_schedule_from", "audio_night_schedule_until" // under the schedule row
    )

    @Test
    fun `every setting that search finds has an explanation`() {
        val bare = SETTINGS_SEARCH_ENTRIES.filter { it.literalTitle == null && it.explanation == 0 }
        assertEquals("Settings without an explanation", emptyList<SettingsSearchEntry>(), bare)
    }

    @Test
    fun `no settings row goes without an explanation`() {
        val call = Regex("""(?<![\w.])Settings(Toggle|Action)Row\(""")
        val bare = settings.walkTopDown().filter { it.extension == "kt" && it.name !in withoutExplanation }.flatMap { file ->
            val text = file.readText()
            call.findAll(text).mapNotNull { match ->
                val row = text.substring(match.range.last + 1).lineSequence().take(4).joinToString("\n")
                val title = Regex("""title = stringResource\(R\.string\.(\w+)\)""").find(row)?.groupValues?.get(1)
                "${file.name}: $title".takeIf { title != null && title !in buttons && "subtitle = null" in row }
            }
        }.toList()
        assertTrue(bare.joinToString("\n", "Say in one line what these do:\n"), bare.isEmpty())
    }
}
