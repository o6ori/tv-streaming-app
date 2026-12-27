package com.nuvio.tv.core.scout

import com.nuvio.tv.domain.model.ScoutPick
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

const val DISCOVER_REST_MS = 60L * 24 * 60 * 60 * 1000
private const val LOAD_BELOW = 5
private const val EMPTY_PAGES = 3
private const val ANSWERS_KEPT = 50

/** What an answer changes outside the deck. Each says whether it changed anything, so taking it back undoes no more than that. */
interface DiscoverActions {
    suspend fun save(pick: ScoutPick, saved: Boolean): Boolean
    suspend fun seen(pick: ScoutPick, seen: Boolean): Boolean

    /** Titles passed over, and when. */
    suspend fun rests(): Map<String, Long>
    suspend fun rest(key: String, since: Long?)

    /** While viewing is private, "seen" only moves on. */
    fun private(): Boolean
}

/**
 * Titles one at a time. An answer shows the next title at once; what it changes is written after it, in the order the
 * answers were given, so [undo] never overtakes the answer it takes back. That happens in [writing], which outlives the
 * page, so leaving it right after an answer loses nothing; [close] ends it once all is written.
 */
class DiscoverDeck(
    private val scope: CoroutineScope,
    private val actions: DiscoverActions,
    private val now: () -> Long = System::currentTimeMillis,
    writing: CoroutineScope = scope,
    /** Page 1, 2, 3 and so on; an empty page is not yet the end, a few in a row are. Null means that it could not be asked. */
    private val load: suspend (page: Int) -> List<ScoutPick>?
) {
    enum class Stage { LOADING, SHOWING, EMPTY, UNREACHABLE }

    private enum class Kind { SAVE, SKIP, SEEN }
    private class Answer(val pick: ScoutPick, val kind: Kind) { @Volatile var changed = false }

    private val _current = MutableStateFlow<ScoutPick?>(null)
    val current: StateFlow<ScoutPick?> = _current.asStateFlow()
    private val _next = MutableStateFlow<ScoutPick?>(null)
    /** The only title worth loading a picture for ahead of time. */
    val next: StateFlow<ScoutPick?> = _next.asStateFlow()
    private val _stage = MutableStateFlow(Stage.LOADING)
    val stage: StateFlow<Stage> = _stage.asStateFlow()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val waiting = ArrayDeque<ScoutPick>()
    private val known = HashSet<String>()
    private val answers = ArrayDeque<Answer>()
    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private var page = 0
    private var emptyPages = 0
    private var loading = false

    init {
        writing.launch {
            for (write in writes) try {
                write()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // One answer that could not be written must not stop the ones after it.
            }
        }
        fill()
    }

    fun save() = answer(Kind.SAVE) { it.changed = actions.save(it.pick, true) }

    fun skip() = answer(Kind.SKIP) {
        it.changed = true
        actions.rest(it.pick.key, now())
    }

    fun seen() {
        val private = actions.private()
        answer(Kind.SEEN) { if (!private) it.changed = actions.seen(it.pick, true) }
    }

    /** Takes back the last answer, wherever it was written, and shows that title again. */
    fun undo() {
        val last = answers.removeLastOrNull() ?: return
        _canUndo.value = answers.isNotEmpty()
        waiting.addFirst(last.pick)
        show()
        writes.trySend {
            if (last.changed) when (last.kind) {
                Kind.SAVE -> actions.save(last.pick, false)
                Kind.SKIP -> actions.rest(last.pick.key, null)
                Kind.SEEN -> actions.seen(last.pick, false)
            }
        }
    }

    fun close() {
        writes.close()
    }

    /** After there was no connection. */
    fun retry() {
        if (_stage.value != Stage.UNREACHABLE) return
        _stage.value = Stage.LOADING
        fill()
    }

    private fun answer(kind: Kind, write: suspend (Answer) -> Unit) {
        val answer = Answer(_current.value ?: return, kind)
        waiting.removeFirst()
        answers.addLast(answer)
        if (answers.size > ANSWERS_KEPT) answers.removeFirst()
        _canUndo.value = true
        writes.trySend { write(answer) }
        show()
        fill()
    }

    private fun show() {
        _current.value = waiting.firstOrNull()
        _next.value = waiting.getOrNull(1)
        _stage.value = when {
            waiting.isNotEmpty() -> Stage.SHOWING
            emptyPages >= EMPTY_PAGES -> Stage.EMPTY
            else -> Stage.LOADING
        }
    }

    private fun fill() {
        if (loading) return
        loading = true
        scope.launch {
            var reached = true
            try {
                while (waiting.size < LOAD_BELOW && emptyPages < EMPTY_PAGES) {
                    val found = load(page + 1)
                    if (found == null) {
                        reached = false
                        break
                    }
                    page++
                    val rests = actions.rests()
                    val fresh = found.filter { pick -> !resting(rests[pick.key]) && known.add(pick.key) }
                    emptyPages = if (fresh.isEmpty()) emptyPages + 1 else 0
                    waiting += fresh
                    if (fresh.isNotEmpty()) show()
                }
            } finally {
                loading = false
            }
            show()
            if (!reached && waiting.isEmpty()) _stage.value = Stage.UNREACHABLE
        }
    }

    private fun resting(since: Long?): Boolean = since != null && now() - since in 0 until DISCOVER_REST_MS
}
