package com.nuvio.tv.ui.screens.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.ui.components.ReadingDialog
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.theme.NuvioTheme

private const val MAX_LINE = 220
private val SENTENCE_END = Regex("""[.!?…]["'”’)]?(?=\s|$)""")

internal data class RecapLine(val episode: Int, val title: String, val text: String)

/** What happened in [season], one short line for each episode; empty when fewer than half have a description. */
internal fun seasonRecap(episodes: List<Video>, season: Int): List<RecapLine> {
    if (season < 1) return emptyList()
    val inSeason = episodes.filter { it.season == season && it.episode != null }.distinctBy { it.episode }.sortedBy { it.episode }
    val lines = inSeason.mapNotNull { episode ->
        episode.overview?.trim()?.takeIf(String::isNotEmpty)?.let { RecapLine(episode.episode!!, episode.title, shortened(it)) }
    }
    return if (lines.size * 2 < inSeason.size) emptyList() else lines
}

/** The season to look back on for someone at [opened]: the one before it, when there is enough to tell. */
internal fun recapBefore(episodes: List<Video>, opened: Int): Int? =
    episodes.mapNotNull { it.season }.filter { it in 1 until opened }.maxOrNull()
        ?.takeIf { seasonRecap(episodes, it).isNotEmpty() }

private fun shortened(text: String): String {
    if (text.length <= MAX_LINE) return text
    val start = text.take(MAX_LINE)
    SENTENCE_END.findAll(start).lastOrNull { it.range.last + 1 < MAX_LINE || text[MAX_LINE].isWhitespace() }
        ?.let { return start.substring(0, it.range.last + 1) }
    return start.take(MAX_LINE - 1).substringBeforeLast(' ').trimEnd(',', ';', ':', ' ') + "…"
}

/** Tells the whole season, so it opens only when the viewer asks. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SeasonRecapDialog(season: Int, lines: List<RecapLine>, onDismiss: () -> Unit) {
    ReadingDialog(
        title = stringResource(R.string.season_recap_title, season),
        subtitle = stringResource(R.string.season_recap_hint),
        width = 720.dp,
        onDismiss = onDismiss
    ) {
        lines.forEach { line ->
            Column(Modifier.padding(bottom = 6.dp)) {
                Text(
                    stringResource(R.string.season_recap_line, line.episode, line.title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = NuvioTheme.colors.TextPrimary
                )
                Text(line.text, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
            }
        }
    }
}
