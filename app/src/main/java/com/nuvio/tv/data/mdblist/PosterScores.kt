package com.nuvio.tv.data.mdblist

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import com.nuvio.tv.domain.model.MDBListRatings
import com.nuvio.tv.domain.model.MDBListSettings
import com.nuvio.tv.domain.model.RottenTomatoesStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class ScoreSource { IMDB, TOMATOES, METACRITIC }

/** One score as it stands on a poster. [low] is a tomato that has gone off. */
data class PosterScore(val source: ScoreSource, val text: String, val low: Boolean = false)

/** As `%.1f` writes it, without the formatter: this runs while posters are drawn. */
internal fun oneDecimal(value: Double): String {
    val tenths = (value * 10).roundToInt()
    return "${tenths / 10}.${tenths % 10}"
}

/** The scores [chosen] that the title has, always in the same order, so an eye that knows the place finds them. */
fun posterScores(ratings: MDBListRatings, chosen: Set<ScoreSource>): List<PosterScore> =
    ScoreSource.entries.filter { it in chosen }.mapNotNull { source ->
        when (source) {
            ScoreSource.IMDB -> ratings.imdb?.let { PosterScore(source, oneDecimal(it)) }
            ScoreSource.TOMATOES -> ratings.tomatoes?.let {
                PosterScore(source, "${it.roundToInt()}%", low = ratings.tomatoesStatus == RottenTomatoesStatus.ROTTEN)
            }
            ScoreSource.METACRITIC -> ratings.metacritic?.let { PosterScore(source, it.roundToInt().toString()) }
        }
    }

/** What the settings ask for on posters; empty means none, and then nothing is looked up either. */
fun MDBListSettings.scoresOnPosters(): Set<ScoreSource> = if (!enabled || !showOnPosters) emptySet() else buildSet {
    if (showImdb) add(ScoreSource.IMDB)
    if (showTomatoes) add(ScoreSource.TOMATOES)
    if (showMetacritic) add(ScoreSource.METACRITIC)
}

/**
 * The scores of the titles whose posters are on screen. A poster asks once and reads the answer while it is drawn, so
 * an answer redraws that poster and rebuilds nothing. Asking waits until the remote rests: scrolling comes first.
 *
 * Used from the main thread, like the posters.
 */
class PosterScoreBook(
    private val scope: CoroutineScope,
    private val remoteRestedMs: () -> Long,
    private val now: () -> Long = System::currentTimeMillis,
    private val look: suspend (id: String, type: String) -> MDBListRatings?
) {
    private data class Title(val id: String, val type: String)

    private val known = LinkedHashMap<Title, androidx.compose.runtime.MutableState<MDBListRatings?>>()
    private val failedAt = HashMap<Title, Long>()
    private val waiting = LinkedHashSet<Title>()
    private var asking: Job? = null
    private val chosenState = mutableStateOf<Set<ScoreSource>>(emptySet())

    /** Read it while drawing, together with what [ratings] returned. */
    val chosen: State<Set<ScoreSource>> get() = chosenState

    fun choose(sources: Set<ScoreSource>) {
        if (chosenState.value != sources) chosenState.value = sources
        askSoon()
    }

    /** The title's ratings, null until they are known. */
    fun ratings(id: String, type: String): State<MDBListRatings?> {
        val title = Title(id, type)
        val state = known.getOrPut(title) { mutableStateOf(null) }
        if (Snapshot.withoutReadObservation { state.value } == null && failedAt[title]?.let { now() - it < AGAIN_AFTER_MS } != true) {
            // The latest asked are the ones on screen; what scrolled by long ago is not worth a request.
            waiting.remove(title)
            waiting += title
            if (waiting.size > MAX_WAITING) waiting.remove(waiting.first())
            askSoon()
        }
        if (known.size > MAX_KNOWN) known.remove(known.keys.first())
        return state
    }

    private fun askSoon() {
        if (asking?.isActive == true || waiting.isEmpty() || Snapshot.withoutReadObservation { chosenState.value }.isEmpty()) return
        asking = scope.launch {
            while (waiting.isNotEmpty() && chosenState.value.isNotEmpty()) {
                delay(GATHER_MS)
                while (remoteRestedMs() < REST_MS) delay(REST_MS - remoteRestedMs().coerceAtLeast(0))
                val titles = waiting.toList()
                waiting.clear()
                val answers = coroutineScope {
                    titles.map { title -> async { title to lookUp(title) } }.awaitAll()
                }
                Snapshot.withMutableSnapshot {
                    answers.forEach { (title, ratings) ->
                        if (ratings != null) known[title]?.value = ratings
                    }
                }
                answers.forEach { (title, ratings) -> if (ratings == null) failedAt[title] = now() else failedAt.remove(title) }
            }
        }
    }

    private suspend fun lookUp(title: Title): MDBListRatings? = try {
        look(title.id, title.type)
    } catch (e: CancellationException) {
        // A sign-out cancels the look-up, not the book.
        kotlinx.coroutines.currentCoroutineContext()[Job]?.let { if (it.isCancelled) throw e }
        null
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val GATHER_MS = 120L
        const val REST_MS = 500L
        const val AGAIN_AFTER_MS = 10 * 60_000L
        const val MAX_WAITING = 200
        const val MAX_KNOWN = 1_500
    }
}
