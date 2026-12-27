package com.nuvio.tv.ui.navigation

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import com.nuvio.tv.core.player.BufferSizing
import com.nuvio.tv.ui.v2.navigation.LocalV2TopChrome
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * False while the page is kept behind another one: it stays built, but is off the screen and must not act. Read it in
 * effects and not while building, or the whole page is built again each time it goes or comes.
 */
internal val LocalPageShown = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(true) }

private const val PAGE_FADE_MS = 160
private const val FAR_AWAY_PX = 50_000f

/** A page that stays built while another covers it. Its lifecycle follows its screen, but only ends when it is let go. */
@Stable
internal class KeptPage(val key: String, private val onDropped: () -> Unit = {}) : LifecycleOwner {
    private val registry = LifecycleRegistry.createUnsafe(this)
    override val lifecycle: Lifecycle get() = registry

    private val shownState = mutableStateOf(false)
    val isShown: State<Boolean> get() = shownState
    var shown by shownState
        internal set
    var order by mutableIntStateOf(0)
        internal set
    /** Whether the page fades in over another kept page, rather than being uncovered by one that goes away. */
    var fadesIn by mutableStateOf(false)
        internal set
    internal var entry: Any? = null
    /** The visit has gone on to a page of its own, such as Settings to Add-ons, and may still come back here. */
    internal var away: Any? = null
    /** Left for good, unless its visit comes back before the remote has been still for a moment. */
    internal var goes = false

    internal fun follow(state: Lifecycle.State) {
        if (registry.currentState == Lifecycle.State.DESTROYED) return
        registry.currentState = if (state < Lifecycle.State.CREATED) Lifecycle.State.CREATED else state
    }

    internal fun end() {
        if (registry.currentState == Lifecycle.State.INITIALIZED) registry.currentState = Lifecycle.State.CREATED
        registry.currentState = Lifecycle.State.DESTROYED
        onDropped()
    }
}

private const val TITLE_KEY = "title:"
/** A title's page is kept only until it is opened; after that it comes and goes with its visits, as other pages do. */
private val KeptPage.isTitle get() = key.startsWith(TITLE_KEY)

/**
 * Settings: built beforehand like Movies and Shows, but every visit gets a new one. It opens as it always did, and what
 * a visit started, such as a sign-in that waits for an answer, ends with it.
 */
private val NEW_EACH_VISIT = setOf(Screen.Settings.route)
private val KeptPage.isNewEachVisit get() = key in NEW_EACH_VISIT

/** How long the remote has been left alone. Building a page holds the screen up, so it waits for such a moment. */
internal object RemoteIdle {
    @Volatile internal var lastKeyAtMs = 0L
    fun onKey() { lastKeyAtMs = android.os.SystemClock.uptimeMillis() }
    fun forMs(): Long = android.os.SystemClock.uptimeMillis() - lastKeyAtMs

    /** Until the remote has been left alone for [ms], for work that nobody waits for. */
    suspend fun await(ms: Long) {
        while (true) {
            val left = ms - forMs()
            if (left <= 0) return
            delay(left.coerceAtMost(ms))
        }
    }
}

private const val PREPARE_AFTER_MS = 3_000L
/** Between two pages, so that a press meanwhile is answered before the next one is built. */
private const val PREPARE_NEXT_MS = 600L
private const val REHEARSE_MS = 900L
private const val AFTER_SHORTAGE_MS = 5 * 60_000L
private const val CLEAR_AFTER_MS = 700L
private const val CLEAR_AT_LATEST_MS = 3_000L

/** A page with made-up contents that asks for nothing and does nothing. */
@Stable
internal class Rehearsal(val key: String, val content: @Composable () -> Unit)

/** `adb shell setprop debug.arc.rehearse 0` leaves the rehearsals out, for comparing on a box; read once. */
private val rehearsalsOn: Boolean by lazy {
    runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            .invoke(null, "debug.arc.rehearse") as? String
    }.getOrNull() != "0"
}

/**
 * Whether pages nobody sees may stay built. Android's warnings do not say: "critical" only means that no other app is left
 * asleep in memory, which on a stick with 1 GB is always so. What counts is what is free, against Android's own line.
 */
internal fun roomForPages(free: BufferSizing.FreeMemory?): Boolean = free != null && free.availBytes >= free.thresholdBytes

/** Holds what a page makes for itself, for as long as only that page needs it. */
private class PageOwner(entry: NavBackStackEntry) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory by entry {
    override val viewModelStore = ViewModelStore()
}

/**
 * Home, Movies and Shows, kept built behind the page that covers them. Building one again takes a Fire TV Stick a
 * quarter of a second in which nothing moves; showing one that is already there takes a frame.
 */
@Stable
internal class KeptPages {
    val pages = mutableStateListOf<KeptPage>()
    private var arrivals = 0
    /** The rehearsal under way, and which have been held: once is enough for as long as the app runs. */
    var rehearsal by mutableStateOf<Rehearsal?>(null)
        private set
    private val rehearsed = mutableSetOf<String>()

    /** Builds [rehearsal]'s page out of sight and lets it go again: the first build of a page takes over twice the later ones. */
    suspend fun rehearse(next: Rehearsal) {
        if (next.key in rehearsed) return
        android.util.Log.i("KeptPages", "rehearsing ${next.key}")
        rehearsal = next
        try {
            delay(REHEARSE_MS)
            rehearsed += next.key
            android.util.Log.i("KeptPages", "rehearsed ${next.key}")
        } finally {
            rehearsal = null
        }
    }

    /** A visit to the page starts. [entry] is that visit: a page can be opened again before its last visit has ended. */
    fun arrive(key: String, entry: Any): KeptPage {
        val page = pages.firstOrNull { it.key == key } ?: KeptPage(key).also { pages += it }
        page.fadesIn = pages.any { it !== page && it.shown }
        page.entry = entry
        page.away = null
        page.goes = false
        page.order = ++arrivals
        page.shown = true
        return page
    }

    /** Memory was short: until then pages are built only when opened, or each would soon be let go again. */
    private var roomAgainAtMs = 0L

    /** Builds a page nobody has opened yet, so that opening it takes a frame as well. */
    fun prepare(key: String, nowMs: Long = SystemClock.uptimeMillis()) {
        if (nowMs < roomAgainAtMs) return
        if (pages.any { it.key == key }) return
        android.util.Log.i("KeptPages", "preparing $key")
        pages += KeptPage(key).also { it.follow(Lifecycle.State.CREATED) }
    }

    /** Builds a title's page out of sight. Only one exists at a time, so it may be built where spare pages are not. */
    fun prepareTitle(key: String, onDropped: () -> Unit) {
        pages += KeptPage(key, onDropped).also { it.follow(Lifecycle.State.CREATED) }
    }

    fun dropTitle(key: String) = pages.filter { it.key == key }.forEach(::drop)

    fun leave(page: KeptPage, entry: Any) {
        if (page.entry !== entry) return
        page.entry = null
        page.follow(Lifecycle.State.CREATED)
        page.shown = false
        page.away = entry
        if (page.isTitle) letGo(page)
    }

    /** What is over but still has to be cleared away, oldest first. */
    private val leftovers = mutableStateListOf<() -> Unit>()

    /** Runs [clear] once the remote is still. Ending a title's page takes a Fire TV Stick a tenth of a second, too long for a press to wait. */
    fun later(clear: () -> Unit) { leftovers += clear }

    /** Lets a title's page go, out of sight at once and out of memory when nobody waits for it. */
    private fun letGo(page: KeptPage) {
        page.goes = true
        later { if (page.goes && page in pages) drop(page) }
    }

    fun letTitleGo(key: String) = pages.filter { it.key == key }.forEach(::letGo)

    fun clearOne() { leftovers.removeFirstOrNull()?.invoke() }

    suspend fun clearWhenStill() {
        while (true) {
            snapshotFlow { leftovers.isNotEmpty() }.first { it }
            delay(CLEAR_AFTER_MS)
            // Somebody who goes on browsing does not get to fill the memory with pages that are over.
            withTimeoutOrNull(CLEAR_AT_LATEST_MS) {
                while (RemoteIdle.forMs() < CLEAR_AFTER_MS) delay(CLEAR_AFTER_MS - RemoteIdle.forMs().coerceAtLeast(0L))
            }
            clearOne()
        }
    }

    /** The visit [entry] is over, rather than behind a page it opened. */
    fun visitEnded(page: KeptPage, entry: Any) {
        if (page.away !== entry) return
        page.away = null
        if (page.isNewEachVisit && page in pages) drop(page)
    }

    /** The one the remote acts on when two are on screen during a fade. */
    fun isFront(page: KeptPage): Boolean = page.shown && pages.none { it.shown && it.order > page.order }

    /** Frees the memory of pages nobody sees, such as before a video starts. */
    fun dropHidden() = pages.filterNot { it.shown }.forEach(::drop)

    /**
     * The system is short of memory while the app is in use. The page last seen stays: it is the one Back leads to, and
     * building it again would take both more time and the same memory.
     */
    fun dropSpare(nowMs: Long = SystemClock.uptimeMillis()) {
        roomAgainAtMs = nowMs + AFTER_SHORTAGE_MS
        android.util.Log.i("KeptPages", "short of memory with ${pages.size} pages kept")
        val back = if (pages.any { it.shown && !it.isTitle }) null else pages.filterNot { it.isTitle }.maxByOrNull { it.order }
        pages.filterNot { it.shown || it === back }.forEach(::drop)
    }

    fun dropAll() {
        pages.toList().forEach(::drop)
        while (leftovers.isNotEmpty()) clearOne()
    }

    private fun drop(page: KeptPage) {
        pages.remove(page)
        page.end()
    }
}

/** Stands in for the page in the navigation graph, and says when the page is on screen. */
@Composable
internal fun KeptPageSlot(kept: KeptPages, key: String, entry: NavBackStackEntry) {
    DisposableEffect(kept, key, entry) {
        val page = kept.arrive(key, entry)
        val observer = LifecycleEventObserver { _, event -> if (page.entry === entry) page.follow(event.targetState) }
        page.follow(entry.lifecycle.currentState)
        entry.lifecycle.addObserver(observer)
        onDispose {
            entry.lifecycle.removeObserver(observer)
            kept.leave(page, entry)
            if (entry.lifecycle.currentState == Lifecycle.State.DESTROYED) kept.visitEnded(page, entry)
            else entry.lifecycle.addObserver(LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_DESTROY) kept.visitEnded(page, entry)
            })
        }
    }
    Box(Modifier.fillMaxSize())
}

/**
 * Draws the kept pages, below the navigation graph's own. [owner] holds their view models: the visits themselves come and
 * go while a page stays. The pages go with it, and all that are hidden go while a video is open.
 */
@Composable
internal fun KeptPagesHost(
    kept: KeptPages,
    owner: NavBackStackEntry?,
    currentRoute: String?,
    prepared: List<String>,
    alsoPrepared: List<String> = emptyList(),
    rehearsals: List<Rehearsal> = emptyList(),
    titles: ReadyTitles? = null,
    title: @Composable (ReadyTitle) -> Unit = {},
    titleCover: @Composable (ReadyTitle) -> Unit = {},
    page: @Composable (String) -> Unit
) {
    val videoOpen = currentRoute == Screen.Player.route || currentRoute == Screen.TwoGames.route
    // Most pages let what is behind them show through, so the kept page fades away as they come. A title covers it.
    val fadesAway = currentRoute != null && !currentRoute.startsWith("detail/") && kept.pages.none { it.key == currentRoute }
    val context = LocalContext.current
    DisposableEffect(kept, context) {
        val callbacks = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() { if (isShort("no other app left")) kept.dropHidden() }
            @Suppress("DEPRECATION")
            override fun onTrimMemory(level: Int) {
                if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL && isShort("warned")) kept.dropSpare()
                if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) kept.dropHidden()
            }
            private fun isShort(why: String): Boolean {
                val free = BufferSizing.read(context)
                android.util.Log.i("KeptPages", "$why: ${free?.availMb} MB free, short under ${free?.thresholdMb}, pages ${kept.pages.size}")
                return !roomForPages(free)
            }
        }
        context.registerComponentCallbacks(callbacks)
        onDispose { context.unregisterComponentCallbacks(callbacks) }
    }
    LaunchedEffect(kept, videoOpen, kept.pages.count { !it.shown }) { if (videoOpen) kept.dropHidden() }
    if (owner == null) return
    LaunchedEffect(kept) { kept.clearWhenStill() }
    LaunchedEffect(kept, currentRoute) {
        if (currentRoute !in prepared) return@LaunchedEffect
        delay(PREPARE_AFTER_MS)
        val steps: List<suspend () -> Unit> =
            rehearsals.filter { rehearsalsOn }.map { suspend { kept.rehearse(it) } } + (prepared + alsoPrepared).map { suspend { kept.prepare(it) } }
        steps.forEach { step ->
            while (RemoteIdle.forMs() < PREPARE_AFTER_MS) delay(PREPARE_AFTER_MS - RemoteIdle.forMs().coerceAtLeast(0L))
            val free = BufferSizing.read(context)
            com.nuvio.tv.core.util.StartWarmUp.nextPages(context.applicationContext)
            // Android warns once and then no more, so whether what is kept still fits is looked at whenever a page has settled.
            if (free != null && !roomForPages(free)) kept.dropSpare() else if (free?.lowMemory != true) step()
            delay(PREPARE_NEXT_MS)
        }
    }
    DisposableEffect(kept, owner.id) {
        onDispose {
            titles?.dropAll()
            kept.dropAll()
        }
    }
    if (titles != null) {
        val rested = titles.rested
        // Pressing OK at the very moment the remote has rested long enough opens the title: then there is nothing to prepare.
        val onRows = currentRoute in prepared
        LaunchedEffect(titles, rested, onRows) {
            if (rested == null || !onRows) return@LaunchedEffect
            if (BufferSizing.read(context)?.lowMemory != true) titles.prepare(rested, context)
        }
        // Elsewhere than on the rows and their titles nobody can open it, and by the return it could be out of date.
        LaunchedEffect(titles, currentRoute) {
            if (currentRoute != null && currentRoute !in prepared && !currentRoute.startsWith("detail/")) titles.dropWaiting()
        }
    }
    val saved = rememberSaveableStateHolder()
    // These pages leave room for the menu, also while a page without one covers them: they must not move meanwhile.
    val menuAbove = LocalV2TopChrome.current
    val menuSeen = remember { booleanArrayOf(false) }
    if (menuAbove) menuSeen[0] = true
    Box(Modifier.fillMaxSize()) {
        kept.pages.forEach { keptPage ->
            key(keptPage) {
                val ready = remember { titles?.find(keptPage.key) }
                val pageContext = LocalContext.current
                if (ready != null) KeptPageFrame(
                    kept, keptPage, fadesAway, cover = { titleCover(ready) }, known = { ready.visitor.awaitDetails(pageContext) }
                ) {
                    CompositionLocalProvider(
                        LocalViewModelStoreOwner provides ready.visitor,
                        LocalSavedStateRegistryOwner provides ready.visitor,
                        LocalLifecycleOwner provides keptPage,
                        LocalPageShown provides keptPage.isShown,
                        LocalV2TopChrome provides false
                    ) {
                        VisitorPresence(ready.visitor)
                        saved.SaveableStateProvider(keptPage.key) { title(ready) }
                    }
                } else if (!keptPage.key.startsWith(TITLE_KEY)) KeptPageFrame(kept, keptPage, fadesAway) {
                    val own = remember { if (keptPage.isNewEachVisit) PageOwner(owner) else null }
                    if (own != null) DisposableEffect(own) {
                        onDispose {
                            own.viewModelStore.clear()
                            if (keptPage.away == null) saved.removeState(keptPage.key)
                        }
                    }
                    CompositionLocalProvider(
                        LocalViewModelStoreOwner provides (own ?: owner),
                        LocalSavedStateRegistryOwner provides owner,
                        LocalLifecycleOwner provides keptPage,
                        LocalPageShown provides keptPage.isShown,
                        LocalV2TopChrome provides (menuSeen[0] || menuAbove)
                    ) {
                        saved.SaveableStateProvider(keptPage.key) { page(keptPage.key) }
                    }
                }
            }
        }
        kept.rehearsal?.let { rehearsal -> key(rehearsal) { RehearsalFrame(kept, rehearsal, owner) } }
    }
}

@Composable
private fun RehearsalFrame(kept: KeptPages, rehearsal: Rehearsal, owner: NavBackStackEntry) {
    // Never shown, so the frame keeps it out of sight and out of the remote's reach, and its Back button asleep.
    val page = remember { KeptPage(rehearsal.key).also { it.follow(Lifecycle.State.CREATED) } }
    val visitor = remember { PageOwner(owner) }
    DisposableEffect(Unit) {
        onDispose {
            page.end()
            visitor.viewModelStore.clear()
        }
    }
    KeptPageFrame(kept, page, false) {
        CompositionLocalProvider(
            LocalViewModelStoreOwner provides visitor,
            LocalLifecycleOwner provides page,
            LocalPageShown provides page.isShown,
            content = rehearsal.content
        )
    }
}

@Composable
internal fun KeptPageFrame(
    kept: KeptPages, page: KeptPage, fadesAway: Boolean, cover: (@Composable () -> Unit)? = null,
    known: (suspend () -> Unit)? = null, content: @Composable () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val hasFocus = remember { booleanArrayOf(false) }
    val alpha = remember { Animatable(if (page.fadesIn) 0f else 1f) }
    LaunchedEffect(page.order, fadesAway) {
        if (fadesAway) {
            alpha.animateTo(0f, tween(PAGE_FADE_MS))
        } else if (page.fadesIn) {
            alpha.snapTo(0f)
            alpha.animateTo(1f, tween(PAGE_FADE_MS, easing = LinearOutSlowInEasing))
        } else alpha.snapTo(1f)
    }
    LaunchedEffect(page.shown) {
        // A page that goes away gives its focus up, or the remote would go on moving something nobody sees.
        if (!page.shown && hasFocus[0]) focusManager.clearFocus(force = true)
    }
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(page.order.toFloat())
            // Out of sight and far off to the upper left, where no press of the remote looks first. It stays placed: a page
            // that is not loses the drawing of every poster on it, and showing it again would draw them all anew.
            .graphicsLayer {
                val shown = page.shown
                this.alpha = if (shown) alpha.value else 0f
                // Each part of the page fades by itself. Fading them as one takes a surface the size of the screen, 8 MB.
                compositingStrategy = CompositingStrategy.ModulateAlpha
                translationX = if (shown) 0f else -FAR_AWAY_PX
                translationY = if (shown) 0f else -FAR_AWAY_PX
            }
            .onFocusChanged { hasFocus[0] = it.hasFocus }
            .focusProperties { onEnter = { if (!kept.isFront(page)) cancelFocusChange() } }
            .focusGroup()
    ) { BuiltInPieces(page.shown, Modifier.fillMaxSize(), cover, known, content) }
}
