package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import coil3.compose.asPainter
import coil3.imageLoader
import coil3.request.SuccessResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

/*
 * What the wide frame needs for the titles one press away is made ready while the rows stand still: their pictures
 * are decoded and their words built and laid out, unseen. A press then only changes what is drawn.
 */

/** How many titles around the chosen one are kept ready. */
internal const val FRAME_NEIGHBOURS = 4

/** How many of them have their words built as well, which takes the screen's own thread a few pictures each. */
internal const val FRAME_NEIGHBOURS_IN_WORDS = 2

/** The rows stand still this long before the chosen title's details are built, and as long again before the next ones'. */
internal const val FRAME_WORDS_REST_MS = 90L

/** `adb shell setprop debug.arc.ahead 0` makes nothing ready ahead of a press, for comparing on a box; read once. */
internal val frameReadyAhead: Boolean by lazy {
    runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            .invoke(null, "debug.arc.ahead") as? String
    }.getOrNull() != "0"
}

/**
 * The titles the frame may show next, likeliest first: on in the way the viewer is going, the one behind, and one
 * further on. A row's end leads to its beginning.
 */
internal fun frameNeighbours(index: Int, count: Int, previous: Int): List<Int> {
    if (count <= 1) return emptyList()
    val back = previous == index + 1
    fun at(steps: Int): Int? {
        val place = index + if (back) -steps else steps
        return when {
            place < 0 -> null
            place >= count -> place - count
            else -> place
        }
    }
    return listOfNotNull(at(1), at(-1), at(2)).filter { it != index }.distinct()
}

/** A title's words; [complete] once nothing more is being looked up. */
internal class FrameDetails(val preview: HeroPreview, val complete: Boolean)

internal val FeaturedPick?.ownerKey: String? get() = (this as? FeaturedPick.Title)?.item?.heroOwnerKey()

/** A title's words in the frame; with its details under the frame once it is [whole]. */
internal data class FramePage(val owner: String, val item: ModernCarouselItem, val whole: Boolean)

/** The titles whose words are built. Changing the chosen title among them builds nothing. */
@Stable
internal class FrameDeck {
    var pages by mutableStateOf<List<FramePage>>(emptyList())
        private set

    /** The chosen title. One that nobody foresaw comes with its name alone, so that the row can go on sliding. */
    fun choose(item: ModernCarouselItem) = put(item, whole = pages.isEmpty())

    /** A title one press away: its name first, its details with [complete], so that no picture has to wait for both. */
    fun foresee(item: ModernCarouselItem) = put(item, whole = false)

    fun complete(item: ModernCarouselItem) = put(item, whole = true)

    fun has(item: ModernCarouselItem): Boolean = pages.any { it.item == item && it.whole }

    fun keepOnly(items: List<ModernCarouselItem>) {
        val owners = items.map { it.heroOwnerKey() }.toSet()
        if (pages.any { it.owner !in owners }) pages = pages.filter { it.owner in owners }
    }

    private fun put(item: ModernCarouselItem, whole: Boolean) {
        val owner = item.heroOwnerKey()
        val at = pages.indexOfFirst { it.owner == owner }
        if (at < 0) {
            pages = pages + FramePage(owner, item, whole)
            return
        }
        val page = FramePage(owner, item, whole || pages[at].whole)
        if (page != pages[at]) pages = pages.toMutableList().also { it[at] = page }
    }
}

/** Whether a title's name is written out: it has no logo to come, or one that is [overdue] and not [drawn] yet. */
internal fun nameInLetters(logo: String?, drawn: String?, complete: Boolean, overdue: Boolean): Boolean =
    if (logo == null) complete || overdue else overdue && drawn != logo

@Composable
internal fun rememberFrameDeck(
    pick: State<FeaturedPick?>,
    neighbours: State<List<ModernCarouselItem>>,
    rowsMoving: () -> Boolean
): FrameDeck {
    val deck = remember { FrameDeck().apply { (Snapshot.withoutReadObservation { pick.value } as? FeaturedPick.Title)?.item?.takeUnless { it.isWaiting }?.let(::choose) } }
    val latestRowsMoving = rememberUpdatedState(rowsMoving)
    val pageShown = com.nuvio.tv.ui.navigation.LocalPageShown.current
    LaunchedEffect(deck, pageShown) {
        snapshotFlow { Triple((pick.value as? FeaturedPick.Title)?.item?.takeUnless { it.isWaiting }, neighbours.value, pageShown.value) }
            .collectLatest { (chosen, near, visible) ->
                chosen?.let(deck::choose)
                // The row starts to slide a picture or two after the title was chosen.
                repeat(3) { withFrameNanos { } }
                untilAtRest(FRAME_WORDS_REST_MS) { latestRowsMoving.value() }
                chosen?.let(deck::complete)
                // Someone who walks on does not wait for this: a press calls the rest off.
                delay(ROWS_REST_MS)
                val wanted = if (visible) near.take(FRAME_NEIGHBOURS_IN_WORDS) else emptyList()
                deck.keepOnly(listOfNotNull(chosen) + wanted)
                for (item in wanted) {
                    if (deck.has(item)) continue
                    deck.foresee(item)
                    delay(FRAME_WORDS_REST_MS)
                    deck.complete(item)
                    delay(FRAME_WORDS_REST_MS)
                }
            }
    }
    return deck
}

internal class FramePicture(val image: coil3.Image, val url: String?, val painter: Painter)

/** Decoded pictures of the titles around the chosen one, held here so that no poster pushes them out. */
internal class FrameShelf {
    private val pictures = java.util.concurrent.ConcurrentHashMap<String, FramePicture>()

    operator fun get(url: String): FramePicture? = pictures[url]
    fun put(url: String, picture: FramePicture) { pictures[url] = picture }
    fun keepOnly(urls: Set<String>) { pictures.keys.retainAll(urls) }
}

@Composable
internal fun rememberFrameShelf(
    pick: State<FeaturedPick?>,
    neighbours: State<List<ModernCarouselItem>>,
    widthPx: Int,
    heightPx: Int
): FrameShelf {
    val context = LocalContext.current
    val shelf = remember(widthPx, heightPx) { FrameShelf() }
    val pageShown = com.nuvio.tv.ui.navigation.LocalPageShown.current
    LaunchedEffect(shelf, pageShown) {
        if (!context.hasRoomForFramePictures(widthPx, heightPx)) return@LaunchedEffect
        // Newer neighbours do not call off the picture being fetched: it is most often still one of them.
        snapshotFlow { neighbours.value to pageShown.value }.conflate().collect { (near, visible) ->
            val wanted = if (visible) near else emptyList()
            val chosen = (pick.value as? FeaturedPick.Title)?.item
            shelf.keepOnly((listOfNotNull(chosen.takeIf { visible }) + wanted).flatMap { it.wideArtwork().urls }.toSet())
            for (item in wanted) {
                if (neighbours.value !== near || !pageShown.value) break
                val urls = item.wideArtwork().urls
                if (urls.any { shelf[it] != null }) continue
                for (url in urls) {
                    val picture = context.framePicture(url, widthPx, heightPx) ?: continue
                    shelf.put(url, picture)
                    break
                }
            }
        }
    }
    return shelf
}

private suspend fun Context.framePicture(url: String, widthPx: Int, heightPx: Int): FramePicture? =
    try {
        // The loader runs its request steps on the caller's thread: keep them off the main thread.
        withContext(Dispatchers.IO) {
            val image = (imageLoader.execute(HeroImageRequests.backdrop(this@framePicture, url, widthPx, heightPx).build()) as? SuccessResult)?.image
            image?.takeIf { it.width > it.height }?.let { FramePicture(it, url, it.asPainter(this@framePicture)) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

private suspend fun Context.hasRoomForFramePictures(widthPx: Int, heightPx: Int): Boolean = withContext(Dispatchers.IO) {
    val manager = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
    val info = android.app.ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
    canWarmDecodedHero(manager.isLowRamDevice, info.totalMem, imageLoader.memoryCache?.maxSize ?: 0, widthPx, heightPx)
}
