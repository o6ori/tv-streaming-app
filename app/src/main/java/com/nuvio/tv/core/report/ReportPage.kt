package com.nuvio.tv.core.report

import android.content.Context
import com.nuvio.tv.data.local.HiddenTitlesStore
import com.nuvio.tv.data.remote.dto.PlaybackIssueAppDto
import com.nuvio.tv.data.remote.dto.PlaybackIssueBoxDto
import com.nuvio.tv.data.remote.dto.PlaybackIssueDeviceDto
import com.nuvio.tv.data.remote.dto.PlaybackIssueNetworkDto
import com.nuvio.tv.data.repository.ArcBreadcrumbs
import com.nuvio.tv.data.repository.ArcCrashFile
import com.nuvio.tv.data.repository.ArcSlowFrames
import com.nuvio.tv.data.repository.PlaybackReportFacts
import com.nuvio.tv.data.repository.ReportText
import com.nuvio.tv.data.repository.reportAppDto
import com.nuvio.tv.data.repository.reportDeviceDto
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.LibraryRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What a report is made of, before cleaning. */
internal data class ReportParts(
    val atMs: Long,
    val app: PlaybackIssueAppDto,
    val device: PlaybackIssueDeviceDto,
    val network: PlaybackIssueNetworkDto? = null,
    val box: PlaybackIssueBoxDto? = null,
    val facts: Map<String, String> = emptyMap(),
    val screens: List<String> = emptyList(),
    val slowFrames: List<String> = emptyList(),
    val playback: List<String> = emptyList(),
    val crash: List<String> = emptyList()
)

/**
 * The report as the phone shows it. It is only ever shown: the person reads it and decides who gets it. The log is left
 * out, as it can name what was watched in ways no rule catches; every other line is cleaned.
 */
internal fun reportText(parts: ReportParts, names: Collection<String>): String {
    val cleaning = ReportCleaning(names)
    fun StringBuilder.section(title: String, lines: List<String>) {
        val shown = lines.mapNotNull(cleaning::line)
        if (shown.isEmpty()) return
        append("\n== ").append(title).append(" ==\n")
        shown.forEach { append(it).append('\n') }
    }
    return buildString {
        append("Curtain report, ").append(SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(parts.atMs))).append('\n')
        with(parts) {
            // Version numbers look like addresses to the rules, and hold nothing private.
            append("App ${app.versionName} (${app.versionCode})").append(if (app.debugBuild) " test version" else "").append('\n')
            append("TV ${device.manufacturer} ${device.model}, Android ${device.androidRelease} (${device.sdkInt}), ${device.supportedAbis.firstOrNull().orEmpty()}\n")
            box?.let { append("Memory ${it.totalMemoryMb} MB, free storage ${it.freeStorageMb} MB, on for ${it.uptimeSeconds / 60} min\n") }
            network?.let {
                append("Network ${it.connection}${if (it.viaVpn) " through a VPN" else ""}")
                it.wifiLinkMbps?.let { speed -> append(", link $speed Mbps") }
                it.wifiSignalDbm?.let { signal -> append(", signal $signal dBm") }
                append('\n')
            }
            section("Setup", facts.map { (name, value) -> "$name: $value" })
            section("Last crash", crash)
            section("Last screens", screens)
            section("Slow moments", slowFrames)
            section("Playback", playback)
        }
    }
}

/** Takes out keys, links, addresses, ids of titles, and every name in [names]: titles seen or kept, and addons. */
internal class ReportCleaning(names: Collection<String>) {
    // Longest first, so that a series is not left half named by a shorter title inside it.
    private val named = names.asSequence().map(String::trim).filter { it.length >= SHORTEST_NAME }.distinct().sortedByDescending { it.length }
        .map { name ->
            // A file writes the same title with dots or underscores.
            val words = name.split(Regex("[\\s._:'-]+")).filter { it.isNotEmpty() }.joinToString("[\\s._:'-]+") { Regex.escape(it) }
            Regex("(?i)(?<![\\p{L}\\p{N}])$words(?![\\p{L}\\p{N}])")
        }.toList()

    fun line(raw: String): String? {
        // Names first: cleaning may cut a name in two, which would then no longer be found.
        val unnamed = named.fold(raw) { text, name -> name.replace(text, "[name]") }
        return ReportText.eventLine(unnamed.replace(OTHER_LINK, "[link]").replace(TITLE_ID, "[title]").replace(FILE_NAME, "[file]"), MAX_LINE)
    }

    private companion object {
        /** A shorter title is an everyday word such as "It", which would tear holes in the whole report. */
        const val SHORTEST_NAME = 4
        const val MAX_LINE = 300
        /** An addon's own kind of link holds its address and settings; ordinary web links are cleaned with the rest. */
        val OTHER_LINK = Regex("""(?i)\b(?!https?://)[a-z][a-z0-9+.-]*://\S+""")
        val TITLE_ID = Regex("""(?i)\btt\d{5,}(?::\d+){0,2}|\b(?:tmdb|tvdb|imdb|kitsu|mal|anilist|anidb|trakt|simkl)[:=/]\s*\d+(?::\d+){0,2}""")
        val FILE_NAME = Regex("""(?i)[^\s"'\[\]]+[. _-](?:2160p|1440p|1080p|720p|576p|480p|web-?dl|webrip|bluray|remux|hdtv|x26[45]|h\.?26[45]|hevc)[^\s"']*|[^\s"'/]+\.(?:mkv|mp4|m4v|avi|m2ts|srt|ass|vtt)\b""")
    }
}

class LocalReport @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val facts: ReportFacts,
    private val addons: AddonRepository,
    private val progress: WatchProgressRepository,
    private val library: LibraryRepository,
    private val hiddenTitles: HiddenTitlesStore,
    private val sports: com.nuvio.tv.core.sports.SportsLinks
) {
    suspend fun text(): String = withContext(Dispatchers.IO) {
        val installed = now(addons.getInstalledAddons()).orEmpty()
        val names = buildList {
            installed.forEach { add(it.displayName); add(it.name) }
            now(progress.allProgress).orEmpty().forEach { add(it.name); it.episodeTitle?.let(::add) }
            now(library.libraryItems).orEmpty().forEach { add(it.name) }
            sports.all.value.forEach { add(it.name) }
            com.nuvio.tv.core.sports.LiveRequests.openedNames().forEach(::add)
            hiddenTitles.current()?.titles.orEmpty().forEach { add(it.name) }
        }
        val crashAt = ArcCrashFile.savedAtMs()
        reportText(
            ReportParts(
                atMs = System.currentTimeMillis(),
                app = reportAppDto(),
                device = reportDeviceDto(),
                network = PlaybackReportFacts.network(context),
                box = PlaybackReportFacts.box(context),
                facts = facts.collect().orEmpty(),
                screens = ArcBreadcrumbs.recent(),
                slowFrames = ArcSlowFrames.lines(),
                playback = PlaybackRecorder.snapshot().events.map { it.text }.takeLast(PLAYBACK_LINES),
                crash = crashAt?.let(ArcCrashFile::linesFor).orEmpty().let(::withoutMessages)
            ),
            names
        )
    }

    /** A store that never answers must not keep the phone waiting. */
    private suspend fun <T> now(flow: Flow<T>): T? = withTimeoutOrNull(WAIT_MS) { flow.first() }

    private companion object {
        const val PLAYBACK_LINES = 150
        const val WAIT_MS = 2_000L
    }
}

private val EXCEPTION_LINE = Regex("""^((?:Caused by: |Suppressed: )?[\w.$]+(?:Exception|Error|Throwable)[\w$]*):.*""")

/** Where the app stopped, without the message, which can quote a link or a title, and without the log below it. */
internal fun withoutMessages(crash: List<String>): List<String> = crash
    .takeWhile { it != ArcCrashFile.LOG_HEADER }
    .map { it.trim() }
    .mapNotNull { line ->
        when {
            line.startsWith("at ") || line.startsWith("... ") || line.startsWith("Crash in thread") || line.startsWith("Playing:") -> line
            else -> EXCEPTION_LINE.find(line)?.groupValues?.get(1) ?: line.takeIf { it.matches(Regex("""[\w.$]+(?:Exception|Error)""")) }
        }
    }
    .take(MAX_CRASH_LINES)

private const val MAX_CRASH_LINES = 80
