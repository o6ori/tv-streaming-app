package com.nuvio.tv.ui.navigation

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.hilt.navigation.HiltViewModelFactory
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.SavedStateViewModelFactory
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.navigation.NavBackStackEntry
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.nuvio.tv.data.mediaserver.ServerCatalog
import com.nuvio.tv.ui.screens.detail.MetaDetailsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What a row knows of the title the remote rests on: all that opening it takes. */
internal data class RestedTitle(
    val id: String,
    val type: String,
    val addonBaseUrl: String?,
    val backdropUrl: String?,
    val logoUrl: String?,
    val description: String?
) {
    fun opensAs(args: Bundle?): Boolean = args != null &&
        args.getString("itemId") == id && args.getString("itemType") == type &&
        args.getString("addonBaseUrl").orEmpty() == addonBaseUrl.orEmpty() &&
        // A visit that starts a video or lands on an episode builds the page differently.
        args.getString("playOnLoad")?.toBooleanStrictOrNull() != true &&
        args.getString("returnToHomeOnBack")?.toBooleanStrictOrNull() != true &&
        listOf("entryVideoId", "returnFocusSeason", "returnFocusEpisode").all { args.getString(it).isNullOrEmpty() }
}

/** Told when the remote has rested on a title for a moment. */
internal val LocalTitleRested = staticCompositionLocalOf<(RestedTitle) -> Unit> { {} }

/** `adb shell setprop debug.arc.ready 0` builds a title's page only when it is opened, for comparing on a box; read once. */
private val readyTitlesOn: Boolean by lazy {
    runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            .invoke(null, "debug.arc.ready") as? String
    }.getOrNull() != "0"
}

/** Waits until the page this is read on is on screen: a page out of sight cannot take the remote. */
internal suspend fun State<Boolean>.awaitShown() {
    if (!value) snapshotFlow { value }.first { it }
}

/** Stands in for the visit a title's page belongs to, as the visit itself starts only when the title is opened. */
internal class TitleVisitor(private val app: Application, val args: Bundle) :
    ViewModelStoreOwner, SavedStateRegistryOwner, HasDefaultViewModelProviderFactory {
    constructor(app: Application, title: RestedTitle) : this(app, Bundle().apply {
        putString("itemId", title.id)
        putString("itemType", title.type)
        putString("addonBaseUrl", title.addonBaseUrl)
        putString("heroBackdropUrl", title.backdropUrl)
        putString("heroLogoUrl", title.logoUrl)
        putBoolean(BUILT_EARLY, true)
        putString(OPENING_TEXT, title.description)
    })
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry
    override val defaultViewModelProviderFactory: ViewModelProvider.Factory = SavedStateViewModelFactory(app, this, args)
    override val defaultViewModelCreationExtras: CreationExtras
        get() = MutableCreationExtras().apply {
            set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, app)
            set(SAVED_STATE_REGISTRY_OWNER_KEY, this@TitleVisitor)
            set(VIEW_MODEL_STORE_OWNER_KEY, this@TitleVisitor)
            set(DEFAULT_ARGS_KEY, args)
        }
    /** The view model the page will ask for; making it starts looking the title up. */
    fun detailsModel(context: Context): MetaDetailsViewModel = ViewModelProvider.create(
        viewModelStore, HiltViewModelFactory(context, defaultViewModelProviderFactory), defaultViewModelCreationExtras
    )[MetaDetailsViewModel::class]

    suspend fun awaitDetails(context: Context) {
        detailsModel(context).uiState.first { it.meta != null || it.error != null }
    }

    private var composed = false
    private var ended = false

    init {
        savedState.performRestore(null)
        enableSavedStateHandles()
        registry.currentState = Lifecycle.State.CREATED
    }

    fun composed(now: Boolean) {
        composed = now
        if (ended && !now) clear()
    }

    /** The visit is over. The page may still be on its way out, and would ask for its view models again. */
    fun end() {
        ended = true
        if (!composed) clear()
    }

    @SuppressLint("RestrictedApi")
    private fun clear() {
        if (registry.currentState == Lifecycle.State.DESTROYED) return
        registry.currentState = Lifecycle.State.DESTROYED
        // A title listens to about a hundred things. Ending them all takes a small box a tenth of a second, mostly while the
        // next title opens, so that is done elsewhere; the screen thread only does the rest.
        val works = viewModelStore.keys().mapNotNull { viewModelStore[it]?.viewModelScope }
        CoroutineScope(Dispatchers.Default).launch {
            works.forEach { it.cancel() }
            withContext(Dispatchers.Main) { viewModelStore.clear() }
        }
    }

    companion object {
        /** Set for a page built before anybody opened it. */
        const val BUILT_EARLY = "builtEarly"
        const val OPENING_TEXT = "openingText"
    }
}

@Stable
internal class ReadyTitle(val key: String, val title: RestedTitle?, val visitor: TitleVisitor) {
    /** What the visit remembers. Until the title is opened there is no visit, and nobody writes here. */
    private val savedState = mutableStateOf(SavedStateHandle())
    val saved: State<SavedStateHandle> get() = savedState

    fun openedBy(entry: NavBackStackEntry) { savedState.value = entry.savedStateHandle }
}

/**
 * The page of the title the remote rests on, built out of sight so that pressing OK only has to show it. One at a time:
 * resting on another title lets the first go. Once opened it lives as long as its visit, like any title's page.
 */
@Stable
internal class ReadyTitles(private val kept: KeptPages, private val app: Application) {
    var rested by mutableStateOf<RestedTitle?>(null)
        private set
    private var waiting by mutableStateOf<ReadyTitle?>(null)
    private val opened = mutableMapOf<String, ReadyTitle>()
    private var count = 0
    private var lostToMemory = 0

    fun rest(title: RestedTitle) {
        if (readyTitlesOn && !ServerCatalog.isCollection(title.id, title.type)) rested = title
    }

    fun find(key: String): ReadyTitle? = waiting?.takeIf { it.key == key } ?: opened.values.firstOrNull { it.key == key }

    /**
     * Each part holds a small box up for a moment, so they come one by one: the last page goes, this title is looked up,
     * and only once that is done and the remote has been still for longer the page is built. Browsing on stops it.
     */
    suspend fun prepare(title: RestedTitle, context: Context) {
        if (lostToMemory >= LOSSES_BEFORE_REST) return
        if (waiting?.title != title) {
            waiting?.key?.let { last ->
                forgetWaiting()
                kept.dropTitle(last)
                delay(BETWEEN_PARTS_MS)
            }
            waiting = ReadyTitle("title:${++count}", title, TitleVisitor(app, title))
        }
        val ready = waiting ?: return
        if (kept.pages.any { it.key == ready.key }) return
        withTimeoutOrNull(LOOK_UP_MAX_MS) { ready.visitor.awaitDetails(context) }
        while (RemoteIdle.forMs() < buildAfterStillMs) delay(buildAfterStillMs - RemoteIdle.forMs().coerceAtLeast(0L))
        if (waiting !== ready) return
        kept.prepareTitle(ready.key) {
            // Let go with the other hidden pages, such as when memory ran short.
            if (waiting === ready) {
                lostToMemory++
                forgetWaiting()
            } else if (opened.values.none { it === ready }) ready.visitor.end()
        }
        Log.i(TAG, "page ${ready.key} is being made ready")
    }

    /**
     * The page for the visit [entry]: the one made ready, or else one that is built now. That one is kept here as well, so
     * that it is cleared away after Back rather than while Back is waited for. Null when the visit has to hold its own.
     */
    fun claim(entry: NavBackStackEntry): ReadyTitle? {
        opened[entry.id]?.let { return it }
        if (!readyTitlesOn) return null
        rested = null
        val made = waiting
        waiting = null
        val ready = if (made?.title?.opensAs(entry.arguments) == true) made.also { lostToMemory = 0 } else {
            // Another title opens right now, and is not to wait for the end of this one.
            if (made != null) {
                if (kept.pages.any { it.key == made.key }) kept.letTitleGo(made.key) else kept.later(made.visitor::end)
            }
            ReadyTitle("title:${++count}", null, TitleVisitor(app, Bundle(entry.arguments ?: Bundle())))
        }
        opened[entry.id] = ready
        ready.openedBy(entry)
        entry.lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY) opened.remove(entry.id)?.visitor?.end()
        })
        val state = when {
            ready !== made -> "is built now"
            kept.pages.any { it.key == ready.key } -> "was ready"
            else -> "was looked up"
        }
        Log.i(TAG, "page ${ready.key} $state")
        return ready
    }

    /** Nobody opened it. */
    fun dropWaiting() {
        rested = null
        val key = waiting?.key ?: return
        forgetWaiting()
        kept.dropTitle(key)
    }

    fun dropAll() {
        dropWaiting()
        opened.values.toList().forEach { it.visitor.end() }
        opened.clear()
    }

    private fun forgetWaiting() {
        waiting?.visitor?.end()
        waiting = null
    }

    private companion object {
        const val TAG = "ReadyTitles"
        /** Lost this often without being opened, the box has no room for it: from then on titles are built when opened. */
        const val LOSSES_BEFORE_REST = 3
        const val BETWEEN_PARTS_MS = 60L
        const val LOOK_UP_MAX_MS = 5_000L
        /** Longer than between two presses while browsing. `adb shell setprop debug.arc.still <ms>` tries another; read once. */
        val buildAfterStillMs: Long by lazy {
            runCatching {
                Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
                    .invoke(null, "debug.arc.still") as? String
            }.getOrNull()?.toLongOrNull() ?: 3_500L
        }
    }
}

/** Keeps [visitor]'s view models for as long as its page is composed. */
@Composable
internal fun VisitorPresence(visitor: TitleVisitor) {
    DisposableEffect(visitor) {
        visitor.composed(true)
        onDispose { visitor.composed(false) }
    }
}
