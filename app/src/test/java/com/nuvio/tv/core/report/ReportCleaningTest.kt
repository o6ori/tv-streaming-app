package com.nuvio.tv.core.report

import com.nuvio.tv.data.remote.dto.PlaybackIssueAppDto
import com.nuvio.tv.data.remote.dto.PlaybackIssueBoxDto
import com.nuvio.tv.data.remote.dto.PlaybackIssueDeviceDto
import com.nuvio.tv.data.remote.dto.PlaybackIssueNetworkDto
import com.nuvio.tv.data.repository.ArcCrashFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportCleaningTest {
    private val key = "a1B2c3D4e5F6a7B8c9D0e1F2a3B4c5D6"
    private val dirty = listOf(
        "Opening The Long Voyage S01E02",
        "file=The.Long.Voyage.S01E02.1080p.WEB-DL.x265-GROUP.mkv",
        "GET https://api.alldebrid.com/v4/link/unlock?agent=x&apikey=$key",
        "manifest https://private.addon.example/c2VjcmV0LWNvbmZpZw/manifest.json",
        "stremio://private.addon.example/$key/manifest.json",
        "Authorization: Bearer $key",
        "Connected to 192.168.1.57:8080 via 10.0.0.5",
        "peer 2001:db8:85a3::8a2e:370:7334",
        "opened tt1234567:1:2 and tmdb:98765",
        "My Family Addon answered in 300 ms"
    )
    private val names = listOf("The Long Voyage", "My Family Addon", "It")

    private fun report() = reportText(
        ReportParts(
            atMs = 0L,
            app = PlaybackIssueAppDto("tv.streamapp.player", "0.2.0", 21, false),
            device = PlaybackIssueDeviceDto("Amazon", "Amazon", "AFTSSS", "sheldon", "9", 28, listOf("armeabi-v7a")),
            network = PlaybackIssueNetworkDto("wifi", viaVpn = false, wifiSignalDbm = -51),
            box = PlaybackIssueBoxDto(null, 922, true, 4100, 7200),
            facts = mapOf("Services" to "AllDebrid", "Addon" to "https://private.addon.example/manifest.json"),
            screens = dirty, slowFrames = dirty, playback = dirty, crash = dirty
        ),
        names
    )

    @Test
    fun `no key, link, addon address, title or IP address is left`() {
        val text = report()
        listOf(key, "private.addon.example", "apikey", "://", "c2VjcmV0", "Long Voyage", "Long.Voyage", "Family Addon",
            "192.168.1.57", "10.0.0.5", "2001:db8", "370:7334", "tt1234567", "98765", "GROUP").forEach { secret ->
            assertFalse("$secret in\n$text", text.contains(secret, ignoreCase = true))
        }
    }

    @Test
    fun `what helps to find the fault stays`() {
        val text = report()
        listOf("App 0.2.0 (21)", "AFTSSS", "Android 9 (28)", "Memory 922 MB", "Services: AllDebrid", "answered in 300 ms", "signal -51 dBm")
            .forEach { assertTrue("$it not in\n$text", text.contains(it)) }
    }

    @Test
    fun `a crash keeps the place and loses what was said about it`() {
        val lines = withoutMessages(
            listOf(
                "java.lang.IllegalStateException: could not play The Long Voyage",
                "\tat com.nuvio.tv.Player.open(Player.kt:12)",
                "Caused by: java.io.IOException: https://cdn.example/$key",
                "\tat okhttp3.Call.execute(Call.kt:5)",
                "said something else",
                ArcCrashFile.LOG_HEADER,
                "I/Player: The Long Voyage"
            )
        )
        assertEquals(
            listOf(
                "java.lang.IllegalStateException", "at com.nuvio.tv.Player.open(Player.kt:12)",
                "Caused by: java.io.IOException", "at okhttp3.Call.execute(Call.kt:5)"
            ),
            lines
        )
    }
}
