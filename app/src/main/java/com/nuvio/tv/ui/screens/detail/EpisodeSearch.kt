package com.nuvio.tv.ui.screens.detail

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.util.normalizeForMatching
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.screens.account.InputField
import com.nuvio.tv.ui.screens.search.titleDistance
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val SEASON_AND_EPISODE = Regex("""\D*(\d{1,3})\s*(?:x|\D*e\D*|\s)\s*(\d{1,4})""")
private val ONE_NUMBER = Regex("""(?:e|ep|episode)?\s*(\d{1,4})""")
private const val MAX_FOUND = 40

/** From this many episodes on, looking along the rows takes long enough for a search to help. */
internal const val EPISODES_WORTH_SEARCHING = 13

/**
 * The episodes [query] may mean, the likeliest first: the number it names ("s2e5", "2x05", "205"), then names, also with
 * a letter wrong, then descriptions with every word in them.
 */
internal fun findEpisodes(episodes: List<Video>, query: String): List<Video> {
    val typed = query.trim().lowercase()
    if (typed.isEmpty()) return emptyList()
    val words = typed.normalizeForMatching().split(' ').filter { it.isNotEmpty() }
    val number = SEASON_AND_EPISODE.matchEntire(typed)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
    val single = ONE_NUMBER.matchEntire(typed)?.groupValues?.get(1)
    val together = single?.takeIf { it.length >= 3 }?.let { it.dropLast(2).toInt() to it.takeLast(2).toInt() }
    return episodes.mapNotNull { episode ->
        val place = episode.season to episode.episode
        val rank = when {
            number != null && place == number -> 0
            together != null && place == together -> 0
            single != null && episode.episode == single.toInt() -> 1
            else -> titleDistance(typed, episode.title)?.let { 2 + it }
                ?: 9.takeIf { words.isNotEmpty() && inDescription(words, episode) }
        }
        rank?.let { episode to it }
    }.sortedWith(compareBy({ it.second }, { it.first.season.let { season -> if (season == 0) Int.MAX_VALUE else season } }, { it.first.episode }))
        .map { it.first }.take(MAX_FOUND)
}

private fun inDescription(words: List<String>, episode: Video): Boolean {
    // One or two letters are at the start of some word in nearly every description.
    if (words.none { it.length >= 3 }) return false
    val text = episode.overview?.normalizeForMatching()?.split(' ') ?: return false
    return words.all { word -> text.any { it.startsWith(word) } }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun EpisodeSearchDialog(
    episodes: List<Video>,
    isWatched: (Video) -> Boolean,
    hideUnwatched: Boolean,
    onPick: (Video) -> Unit,
    onDismiss: () -> Unit
) {
    var typed by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Video>?>(null) }
    val field = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { field.requestFocusAfterFrames() }
    LaunchedEffect(typed) {
        if (typed.isBlank()) {
            found = null
            return@LaunchedEffect
        }
        delay(150)
        found = withContext(Dispatchers.Default) { findEpisodes(episodes, typed) }
    }
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.episode_search_title),
        subtitle = stringResource(R.string.episode_search_hint),
        width = 720.dp,
        usePlatformDefaultWidth = false
    ) {
        InputField(
            value = typed,
            onValueChange = { typed = it },
            placeholder = stringResource(R.string.episode_search_placeholder),
            imeAction = ImeAction.Search,
            onImeAction = {
                keyboard?.hide()
                focus.moveFocus(FocusDirection.Down)
            },
            modifier = Modifier.fillMaxWidth().focusRequester(field)
        )
        val shown = found
        if (shown?.isEmpty() == true) {
            Text(
                stringResource(R.string.episode_search_none),
                style = MaterialTheme.typography.bodyLarge,
                color = NuvioTheme.colors.TextSecondary
            )
        } else if (shown != null) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.id }) { episode ->
                    val watched = isWatched(episode)
                    SettingsActionRow(
                        title = stringResource(R.string.episode_search_result, episode.season ?: 0, episode.episode ?: 0, episode.title),
                        subtitle = if (watched || !hideUnwatched) episode.overview?.takeIf(String::isNotBlank) else null,
                        titleTrailingIcon = if (watched) Icons.Default.Check else null,
                        onClick = { onPick(episode) }
                    )
                }
            }
        }
    }
}
