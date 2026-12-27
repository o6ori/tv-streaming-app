package com.nuvio.tv.ui.screens.search

import android.os.SystemClock
import android.view.KeyEvent
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.server.PhonePages
import com.nuvio.tv.core.server.PhoneRemote
import com.nuvio.tv.core.server.RemoteTitle
import com.nuvio.tv.core.server.rememberPhoneRemote
import com.nuvio.tv.data.local.rememberHiddenTitles
import com.nuvio.tv.domain.model.DiscoverLocation
import com.nuvio.tv.domain.model.isSeriesLikeType
import com.nuvio.tv.domain.model.withoutHidden
import com.nuvio.tv.ui.components.EmptyScreenState
import com.nuvio.tv.ui.components.GridContentCard
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.LocalLandscapePosterMode
import com.nuvio.tv.ui.components.LocalPosterScores
import com.nuvio.tv.ui.components.PosterCardDefaults
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsHost
import com.nuvio.tv.ui.screens.home.HeroBackdropState
import com.nuvio.tv.ui.screens.kidslock.kidsNeedKey
import com.nuvio.tv.ui.screens.phonesetup.PhoneCodeDialog
import com.nuvio.tv.ui.screens.phonesetup.rememberPhonePage
import com.nuvio.tv.ui.screens.scout.ask.AskAccessViewModel
import com.nuvio.tv.ui.screens.scout.ask.AskSearchLine
import com.nuvio.tv.ui.screens.scout.ask.askLineSentence
import com.nuvio.tv.ui.screens.scout.ask.askLineWanted
import com.nuvio.tv.ui.theme.NuvioPrimitives
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.RtlKeyUtils
import com.nuvio.tv.ui.util.dpadRepeatThrottle
import com.nuvio.tv.ui.util.isRtlLayout
import com.nuvio.tv.ui.v2.appearance.LocalArtworkAccent
import com.nuvio.tv.ui.v2.appearance.LocalV2Appearance
import com.nuvio.tv.ui.v2.appearance.V2Atmosphere
import com.nuvio.tv.ui.v2.components.arcControlFocusContent
import com.nuvio.tv.ui.v2.components.arcControlSurface
import com.nuvio.tv.ui.v2.components.arcSurfaceColor
import com.nuvio.tv.ui.v2.components.sidebarPageContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PAGE_WIDTH_DP = 960f
private const val POSTERS_ACROSS = 4
private const val RECENT_SHOWN = 3
private const val IME_FOCUS_RESET_WINDOW_MS = 500L
/** The posters' focus ring needs this much room at the sides, or the grid cuts it off. */
private val RingRoom = 6.dp
private val PosterWidth = 143.5.dp
private val PosterHeight = 215.dp
private val PosterGap = 11.5.dp

/** Letters at the left, posters at the right: Home's titles until something is typed, then what was found. */
@Composable
fun SearchScreen(
    viewModel: SearchViewModel = hiltViewModel(),
    onNavigateToDetail: (String, String, String) -> Unit,
    onOpenDiscover: () -> Unit = {},
    onAskScout: (String) -> Unit = {},
    askAccess: AskAccessViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val explore by viewModel.explore.collectAsState()
    val hidden = rememberHiddenTitles()
    val askHasKey by askAccess.hasKey.collectAsState()
    val watchedMovieIds by viewModel.watchedMovieIds.collectAsState()
    val watchedSeriesIds by viewModel.watchedSeriesIds.collectAsState()
    val scope = rememberCoroutineScope()
    val scores = LocalPosterScores.current
    val artworkAccent = LocalArtworkAccent.current
    val rtl = isRtlLayout()
    val endKey = RtlKeyUtils.endDpadKey(rtl)
    val startKey = RtlKeyUtils.startDpadKey(rtl)

    LaunchedEffect(Unit) { viewModel.loadExplore() }

    val query = uiState.query.trim()
    val finding = query.length >= MIN_SEARCH_QUERY_LENGTH
    val waiting = finding && (uiState.isSearching || uiState.submittedQuery.trim() != query)

    val grid = rememberLazyGridState()
    val keyFocus = remember { List(SEARCH_LETTERS.length + 2) { FocusRequester() } }
    val wordsFocus = remember { FocusRequester() }
    val askFocus = remember { FocusRequester() }
    val posterFocus = remember { mutableMapOf<String, FocusRequester>() }
    var lastKey by rememberSaveable { mutableIntStateOf(0) }
    var focusedPoster by remember { mutableStateOf<String?>(null) }
    var postersFocused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var phoneCode by rememberSaveable { mutableStateOf(false) }
    // Stays open once something came from the phone: people go on typing there while they look at the posters.
    var phoneWanted by rememberSaveable { mutableStateOf(false) }
    /** The words whose results take focus as soon as they are there: spoken, picked or sent from elsewhere. */
    var headedFor by remember { mutableStateOf<String?>(null) }

    val shown = remember { ShownPosters() }
    val posters = remember(uiState.catalogRows, finding, query, explore, hidden) {
        shown.next(
            if (finding) foundPosters(uiState.catalogRows, query) else explore.orEmpty(),
            source = if (finding) query else "",
            keepOrder = postersFocused
        ).filter { listOf(it.item).withoutHidden(hidden).isNotEmpty() }
    }

    fun focusKeys() {
        runCatching { keyFocus[lastKey].requestFocus() }
    }

    val askLine = askHasKey && finding && askLineWanted(query, noResults = !waiting && posters.isEmpty())

    fun focusPosters() {
        val visible = grid.layoutInfo.visibleItemsInfo
        val target = visible.firstOrNull { it.key == focusedPoster } ?: visible.firstOrNull { it.offset.y >= 0 } ?: visible.firstOrNull()
        val poster = target?.let { posterFocus[it.key] }
        if (poster != null) runCatching { poster.requestFocus() } else if (askLine) runCatching { askFocus.requestFocus() }
    }

    val type: (String) -> Unit = { words ->
        headedFor = null
        viewModel.onEvent(SearchEvent.QueryChanged(words.take(PhonePages.MAX_SEARCH)))
    }
    val searchAndGo: (String) -> Unit = { words ->
        editing = false
        viewModel.onEvent(SearchEvent.QueryChanged(words))
        viewModel.onEvent(SearchEvent.SubmitSearch)
        headedFor = words.trim()
    }

    val voice = rememberSearchVoice(onWords = searchAndGo)

    // A new search starts at the top, and the poster that had focus may be gone.
    var searchedFor by remember { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (query == searchedFor) return@LaunchedEffect
        searchedFor = query
        if (postersFocused) focusKeys()
        focusedPoster = null
        grid.scrollToItem(0)
    }

    LaunchedEffect(headedFor, uiState.focusReadyQuery, posters.isEmpty(), askLine) {
        val words = headedFor ?: return@LaunchedEffect
        if (askLine && askLineSentence(words)) {
            repeat(2) { withFrameNanos { } }
            runCatching { askFocus.requestFocus() }
            headedFor = null
        } else if (uiState.focusReadyQuery == words && posters.isNotEmpty()) {
            repeat(2) { withFrameNanos { } }
            focusPosters()
            headedFor = null
        }
    }

    // The page opens on A, or on the poster a title was opened from.
    LaunchedEffect(Unit) {
        if (SearchLaunchQuery.pending.value != null) return@LaunchedEffect
        val opened = viewModel.openedPosterKey
        viewModel.openedPosterKey = null
        repeat(2) { withFrameNanos { } }
        if (opened != null) {
            focusedPoster = opened
            repeat(8) {
                val poster = posterFocus[opened]
                if (poster != null && runCatching { poster.requestFocus() }.isSuccess && postersFocused) return@LaunchedEffect
                withFrameNanos { }
            }
        }
        focusKeys()
    }
    LaunchedEffect(Unit) {
        SearchLaunchQuery.pending.filterNotNull().collect {
            val words = SearchLaunchQuery.take() ?: return@collect
            repeat(2) { withFrameNanos { } }
            focusKeys()
            searchAndGo(words)
        }
    }

    // Words typed on a paired phone's remote, and the titles they found for it to pick from.
    val phoneRemote = rememberPhoneRemote()
    if (phoneRemote != null) {
        val phoneWords by phoneRemote.words.collectAsStateWithLifecycle()
        LaunchedEffect(phoneWords) {
            val words = phoneWords ?: return@LaunchedEffect
            phoneRemote.words.value = null
            if (words.isNotBlank()) searchAndGo(words.trim())
        }
        LaunchedEffect(posters, uiState.submittedQuery) {
            phoneRemote.shown = if (uiState.submittedQuery.isBlank()) emptyList() else posters.take(PhoneRemote.MAX_TITLES)
                .map { RemoteTitle(it.item.apiType, it.item.id, it.item.name, it.item.releaseInfo.orEmpty()) }
        }
        DisposableEffect(phoneRemote) { onDispose { phoneRemote.shown = emptyList() } }
    }

    val latestType by rememberUpdatedState(type)
    val phonePage = rememberPhonePage(
        wanted = phoneWanted,
        maxBytes = PhonePages.MAX_SEARCH * 4,
        page = { context, word -> PhonePages.search(context, word, viewModel.uiState.value.query) },
        onSent = { bytes ->
            scope.launch(Dispatchers.Main.immediate) {
                phoneCode = false
                latestType(bytes.toString(Charsets.UTF_8).filterNot(Char::isISOControl))
            }
            true
        }
    )

    // More of what the add-ons found, once the end of the posters comes near.
    LaunchedEffect(grid, posters.size, finding) {
        if (!finding || posters.isEmpty()) return@LaunchedEffect
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            if (last >= posters.size - 2 * POSTERS_ACROSS) viewModel.uiState.value.catalogRows.filter { it.hasMore && !it.isLoading }
                .forEach { viewModel.onEvent(SearchEvent.LoadMoreCatalog(it.catalogId, it.addonId, it.apiType)) }
        }
    }

    BackHandler(enabled = postersFocused) { focusKeys() }
    BackHandler(enabled = editing) {
        editing = false
        scope.launch {
            withFrameNanos { }
            runCatching { wordsFocus.requestFocus() }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                if (native.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                if (native.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER) headedFor = null
                if (editing) return@onPreviewKeyEvent false
                // A real keyboard types straight in.
                val typed = viewModel.uiState.value.query
                when {
                    native.keyCode == KeyEvent.KEYCODE_DEL -> type(typed.dropLast(1))
                    native.isCtrlPressed || native.isAltPressed -> return@onPreviewKeyEvent false
                    native.isPrintingKey || (native.keyCode == KeyEvent.KEYCODE_SPACE && typed.isNotEmpty()) -> {
                        val letter = native.unicodeChar.takeIf { it > 0 && it and android.view.KeyCharacterMap.COMBINING_ACCENT == 0 } ?: return@onPreviewKeyEvent false
                        type(typed + letter.toChar())
                    }
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
    ) {
        LocalV2Appearance.current?.let { V2Atmosphere(background = it.settingsBackground, titlePage = true) }
        val window = LocalWindowInfo.current.containerSize
        val density = LocalDensity.current
        // The letters and four posters fill the page exactly, so it is measured in halves of a 1920 wide screen whatever the app's scale is.
        val page = remember(window, density) { if (window.width > 0) Density(window.width / PAGE_WIDTH_DP, density.fontScale) else density }
        CompositionLocalProvider(LocalDensity provides page) {
            Row(Modifier.sidebarPageContent().fillMaxSize().dpadRepeatThrottle()) {
                Column(Modifier.padding(start = 34.5.dp, top = SearchTop).width(260.dp)) {
                    SearchWords(
                        typed = uiState.query,
                        heard = voice?.takeIf { it.listening }?.heard,
                        editing = editing,
                        onEditing = { editing = it },
                        onTyped = type,
                        onDone = { searchAndGo(viewModel.uiState.value.query) },
                        suggestions = uiState.suggestions,
                        focus = wordsFocus,
                        onLeave = ::focusPosters,
                        endKey = endKey,
                        voice = voice,
                        onPhone = { phoneCode = true; phoneWanted = true }
                    )
                    SearchKeys(
                        focus = keyFocus,
                        onKey = { type(typedAfter(viewModel.uiState.value.query, it)) },
                        onClear = { type("") },
                        onFocused = { lastKey = it },
                        onLeave = ::focusPosters,
                        endKey = endKey,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                    RecentSearches(
                        recent = uiState.recentSearches,
                        onPick = searchAndGo,
                        onRemove = { viewModel.onEvent(SearchEvent.RemoveRecentSearch(it)) },
                        onEmpty = { runCatching { keyFocus[SEARCH_KEY_DELETE].requestFocus() } },
                        onLeave = ::focusPosters,
                        endKey = endKey,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
                Column(Modifier.padding(start = 23.5.dp - RingRoom, top = SearchTop).width(PosterWidth * POSTERS_ACROSS + PosterGap * (POSTERS_ACROSS - 1) + RingRoom * 2)) {
                    Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = RingRoom), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = when {
                                !finding -> stringResource(R.string.search_explore_title)
                                uiState.nearMatchesFor.isNotEmpty() -> stringResource(R.string.search_near_matches, uiState.nearMatchesFor)
                                else -> stringResource(R.string.network_results_title)
                            },
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
                            color = NuvioTheme.colors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (!finding && uiState.discoverLocation == DiscoverLocation.IN_SEARCH) DiscoverLink(onOpenDiscover)
                    }
                    if (askLine) AskSearchLine(
                        query = query,
                        onClick = { onAskScout(query) },
                        modifier = Modifier.padding(top = 6.dp).focusRequester(askFocus).leavesToKeys(startKey, ::focusKeys),
                        inset = RingRoom
                    )
                    if (posters.isEmpty()) {
                        SearchRest(finding = finding, waiting = if (finding) waiting else explore == null, error = uiState.error)
                    } else {
                        CompositionLocalProvider(LocalLandscapePosterMode provides false) {
                            PosterGrid(
                                posters = posters,
                                grid = grid,
                                focusOf = { posterFocus.getOrPut(it) { FocusRequester() } },
                                isWatched = { if (isSeriesLikeType(it.item.apiType)) it.item.id in watchedSeriesIds else it.item.id in watchedMovieIds },
                                scoreOf = { poster -> poster.item.imdbRating ?: scores?.book?.ratings(poster.item.id, poster.item.apiType)?.value?.imdb?.toFloat() },
                                onHasFocus = { has ->
                                    // Going to the posters says these words were the right ones.
                                    if (has && !postersFocused && finding) viewModel.onEvent(SearchEvent.RememberSearchFromTextInput)
                                    postersFocused = has
                                },
                                onFocused = { poster ->
                                    focusedPoster = poster.key
                                    val item = poster.item
                                    artworkAccent?.select(poster.key, item.poster)
                                    HeroBackdropState.selectPageArtwork("${item.rawType}:${item.id}", viewModel.getCachedBackdrop(item.id, item.rawType) ?: item.backdropUrl)
                                    viewModel.prefetchMetaOnFocus(item.id, item.rawType)
                                },
                                onOpen = { poster ->
                                    val item = poster.item
                                    viewModel.openedPosterKey = poster.key
                                    HeroBackdropState.update(viewModel.getCachedBackdrop(item.id, item.apiType) ?: item.backdropUrl)
                                    onNavigateToDetail(item.id, item.apiType, poster.addonBaseUrl)
                                },
                                onHold = { viewModel.posterOptions.show(it.item, it.addonBaseUrl) },
                                startKey = startKey,
                                onLeave = ::focusKeys
                            )
                        }
                    }
                }
            }
        }
    }

    if (phoneCode) PhoneCodeDialog(stringResource(R.string.search_from_phone), phonePage, onDismiss = { phoneCode = false; phoneWanted = false })

    val posterOptions by viewModel.posterOptions.state.collectAsState()
    PosterOptionsHost(
        state = posterOptions,
        controller = viewModel.posterOptions,
        onNavigateToDetail = { id, type, addonBaseUrl ->
            viewModel.openedPosterKey = focusedPoster
            HeroBackdropState.update(posters.firstOrNull { it.item.id == id }?.item?.backdropUrl)
            onNavigateToDetail(id, type, addonBaseUrl)
        }
    )
}

/** Where the page starts, below the room the top menu has. */
private val SearchTop = 8.dp

/** The posters on the screen. While somebody walks through them, late answers go to the end instead of in between. */
private class ShownPosters {
    private var list: List<SearchPoster> = emptyList()
    private var source: String? = null

    fun next(found: List<SearchPoster>, source: String, keepOrder: Boolean): List<SearchPoster> {
        list = if (keepOrder && source == this.source) inShownOrder(list, found) else found
        this.source = source
        return list
    }
}

/** Left goes back to the letters. */
private fun Modifier.leavesToKeys(startKey: Int, focusKeys: () -> Unit): Modifier = onPreviewKeyEvent {
    val event = it.nativeKeyEvent
    if (event.keyCode != startKey) return@onPreviewKeyEvent false
    if (event.action == KeyEvent.ACTION_DOWN) focusKeys()
    true
}

@Composable
private fun PosterGrid(
    posters: List<SearchPoster>,
    grid: LazyGridState,
    focusOf: (String) -> FocusRequester,
    isWatched: (SearchPoster) -> Boolean,
    scoreOf: (SearchPoster) -> Float?,
    onHasFocus: (Boolean) -> Unit,
    onFocused: (SearchPoster) -> Unit,
    onOpen: (SearchPoster) -> Unit,
    onHold: (SearchPoster) -> Unit,
    startKey: Int,
    onLeave: () -> Unit
) {
    val style = remember { PosterCardDefaults.Style.copy(width = PosterWidth, height = PosterHeight) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(POSTERS_ACROSS),
        state = grid,
        modifier = Modifier.fillMaxSize().onFocusChanged { onHasFocus(it.hasFocus) }.focusGroup(),
        contentPadding = PaddingValues(start = RingRoom, end = RingRoom, top = 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(PosterGap),
        verticalArrangement = Arrangement.spacedBy(PosterGap)
    ) {
        itemsIndexed(posters, key = { _, poster -> poster.key }, contentType = { _, _ -> "poster" }) { index, poster ->
            Box(if (index % POSTERS_ACROSS == 0) Modifier.leavesToKeys(startKey, onLeave) else Modifier) {
                GridContentCard(
                    item = poster.item,
                    onClick = { onOpen(poster) },
                    posterCardStyle = style,
                    showLabel = false,
                    showScores = false,
                    isWatched = isWatched(poster),
                    focusRequester = remember(poster.key) { focusOf(poster.key) },
                    onLongPress = { onHold(poster) },
                    onFocused = { onFocused(poster) }
                )
                scoreOf(poster)?.takeIf { it > 0f }?.let { ImdbScore(it, Modifier.padding(6.dp)) }
            }
        }
    }
}

@Composable
private fun ImdbScore(score: Float, modifier: Modifier) {
    Text(
        text = remember(score) {
            buildAnnotatedString {
                withStyle(SpanStyle(color = NuvioPrimitives.imdb)) { append("IMDb ") }
                append("%.1f".format(java.util.Locale.US, score))
            }
        },
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold),
        color = Color.White,
        maxLines = 1,
        modifier = modifier.background(arcSurfaceColor(Color.Black.copy(alpha = 0.72f)), RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 2.dp)
    )
}

/** What stands in the posters' place while there are none. */
@Composable
private fun SearchRest(finding: Boolean, waiting: Boolean, error: String?) {
    val needsKey = finding && kidsNeedKey()
    when {
        waiting -> Box(Modifier.fillMaxWidth().height(340.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
        !finding -> EmptyScreenState(stringResource(R.string.search_start_title), stringResource(R.string.search_start_subtitle), Icons.Default.Search, height = 340.dp)
        needsKey -> EmptyScreenState(stringResource(R.string.kids_no_key_title), stringResource(R.string.kids_no_key_body), Icons.Default.Search, height = 340.dp)
        else -> EmptyScreenState(
            stringResource(R.string.search_no_results_title), error ?: stringResource(R.string.search_no_results_subtitle), Icons.Default.Search, height = 340.dp
        )
    }
}

/** What was typed, large, with voice and the phone beside it. OK on the words opens the TV's own keyboard, for other alphabets. */
@Composable
private fun SearchWords(
    typed: String,
    heard: String?,
    editing: Boolean,
    onEditing: (Boolean) -> Unit,
    onTyped: (String) -> Unit,
    onDone: () -> Unit,
    suggestions: List<String>,
    focus: FocusRequester,
    onLeave: () -> Unit,
    endKey: Int,
    voice: SearchVoice?,
    onPhone: () -> Unit
) {
    val style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.5.sp, lineHeight = 34.sp)
    var lastButton by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(36.dp).focusGroup().onPreviewKeyEvent {
            val event = it.nativeKeyEvent
            if (editing || event.keyCode != endKey || !lastButton) return@onPreviewKeyEvent false
            if (event.action == KeyEvent.ACTION_DOWN) onLeave()
            true
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (editing) {
            WordsField(typed, onTyped, onDone, onEnd = { onEditing(false) }, suggestions, style, Modifier.weight(1f))
        } else {
            var focused by remember { mutableStateOf(false) }
            val line = NuvioTheme.colors.TextPrimary
            val words = heard ?: typed
            Box(
                Modifier
                    .weight(1f)
                    .focusRequester(focus)
                    .onFocusChanged { focused = it.isFocused }
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onEditing(true) }
                    .drawBehind { if (focused) drawRect(line, topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - 2.dp.toPx()), size = size.copy(height = 2.dp.toPx())) }
            ) {
                Text(
                    text = words.ifEmpty { stringResource(R.string.nav_search) },
                    style = style,
                    color = if (words.isEmpty() || heard != null) NuvioTheme.colors.TextTertiary else NuvioTheme.colors.TextPrimary,
                    maxLines = 1,
                    softWrap = false,
                    // The end is what is being typed.
                    overflow = TextOverflow.StartEllipsis
                )
            }
        }
        if (voice != null) RoundButton(Icons.Default.Mic, stringResource(R.string.cd_voice_search), voice::start, active = voice.listening, loudness = { voice.loudness })
        RoundButton(Icons.Default.PhoneAndroid, stringResource(R.string.search_from_phone), onPhone, onFocused = { lastButton = it })
    }
}

@Composable
private fun RoundButton(
    icon: ImageVector,
    name: String,
    onClick: () -> Unit,
    active: Boolean = false,
    loudness: () -> Float = { 0f },
    onFocused: (Boolean) -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    val accent = NuvioTheme.colors.Secondary
    Box(
        Modifier
            .size(34.dp)
            .drawBehind { if (active) drawCircle(accent.copy(alpha = 0.35f), radius = size.minDimension / 2 * (1.1f + 0.35f * loudness())) }
            .arcControlSurface(focused, CircleShape, NuvioTheme.colors.BackgroundCard)
            .onFocusChanged {
                focused = it.isFocused
                onFocused(it.isFocused)
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint = when {
            active -> accent
            focused -> arcControlFocusContent(Color.White)
            else -> NuvioTheme.colors.TextPrimary
        })
    }
}

/** The typed words as a field of the TV's own keyboard, with the titles they may become above its keys. */
@Composable
private fun WordsField(
    typed: String,
    onTyped: (String) -> Unit,
    onDone: () -> Unit,
    onEnd: () -> Unit,
    suggestions: List<String>,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val view = LocalView.current
    val openedAt = remember { SystemClock.uptimeMillis() }
    var field by remember { mutableStateOf(TextFieldValue(typed, TextRange(typed.length))) }
    var had by remember { mutableStateOf(false) }
    if (field.text != typed) field = resyncSearchField(field, typed)
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        withFrameNanos { }
        keyboard?.show()
    }
    // The keyboard rebuilds its strip as the words change, so it gets them again even when they are the same.
    LaunchedEffect(typed, suggestions) {
        val input = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return@LaunchedEffect
        input.displayCompletions(view, suggestions.mapIndexed { index, name -> CompletionInfo(index.toLong(), index, name) }.toTypedArray())
    }
    DisposableEffect(Unit) { onDispose { keyboard?.hide() } }
    BasicTextField(
        value = field,
        onValueChange = { next ->
            // Some keyboards empty the field as they open.
            val emptiedOnOpening = next.text.isEmpty() && field.text.isNotEmpty() && SystemClock.uptimeMillis() - openedAt < IME_FOCUS_RESET_WINDOW_MS
            if (!emptiedOnOpening) {
                val edited = searchFieldEdit(field, next)
                field = next
                edited?.let(onTyped)
            }
        },
        singleLine = true,
        textStyle = style.copy(color = NuvioTheme.colors.TextPrimary),
        cursorBrush = SolidColor(NuvioTheme.colors.TextPrimary),
        keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Search, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onSearch = { onDone() }, onDone = { onDone() }),
        modifier = modifier
            .focusRequester(focus)
            .onFocusChanged {
                if (it.isFocused) had = true else if (had) onEnd()
            }
    )
}

/** The text to send for an edit, or null when only the cursor or selection moved. */
internal fun searchFieldEdit(current: TextFieldValue, edited: TextFieldValue): String? =
    edited.text.takeIf { it != current.text }

/** The field after the query changed: one that catches up with what was typed keeps the cursor, any other goes to the end. */
internal fun resyncSearchField(field: TextFieldValue, query: String): TextFieldValue =
    if (field.text == query) field else TextFieldValue(text = query, selection = TextRange(query.length))

@Composable
private fun DiscoverLink(onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Text(
        text = stringResource(R.string.nav_discover),
        style = MaterialTheme.typography.bodyMedium,
        color = if (focused) arcControlFocusContent(Color.White) else NuvioTheme.colors.TextSecondary,
        modifier = Modifier
            .then(if (focused) Modifier.arcControlSurface(true, CircleShape, NuvioTheme.colors.FocusBackground) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    )
}

/** The last searches; the cross beside one forgets it. */
@Composable
private fun RecentSearches(
    recent: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onEmpty: () -> Unit,
    onLeave: () -> Unit,
    endKey: Int,
    modifier: Modifier
) {
    if (recent.isEmpty()) return
    val crosses = remember { mutableMapOf<String, FocusRequester>() }
    val first = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    // Down from any key lands on the words, never on a cross.
    Column(modifier.focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Down) first.requestFocus() } }.focusGroup()) {
        recent.take(RECENT_SHOWN).forEachIndexed { index, words ->
            key(words) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    var focused by remember { mutableStateOf(false) }
                    Text(
                        text = words,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (focused) arcControlFocusContent(Color.White) else NuvioTheme.colors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .offset(x = (-10).dp)
                            .then(if (focused) Modifier.arcControlSurface(true, CircleShape, NuvioTheme.colors.FocusBackground) else Modifier)
                            .then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                            .onFocusChanged { focused = it.isFocused }
                            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onPick(words) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                    var crossFocused by remember { mutableStateOf(false) }
                    val name = stringResource(R.string.cd_remove_recent_search, words)
                    Box(
                        Modifier
                            .size(28.dp)
                            .then(if (crossFocused) Modifier.arcControlSurface(true, CircleShape, NuvioTheme.colors.FocusBackground) else Modifier)
                            .focusRequester(crosses.getOrPut(words) { FocusRequester() })
                            .onFocusChanged { crossFocused = it.isFocused }
                            .onPreviewKeyEvent {
                                val event = it.nativeKeyEvent
                                if (event.keyCode != endKey) return@onPreviewKeyEvent false
                                if (event.action == KeyEvent.ACTION_DOWN) onLeave()
                                true
                            }
                            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) {
                                // Focus moves on before the row goes, or it would fall somewhere by chance.
                                val next = recent.getOrNull(index + 1)?.takeIf { index + 1 < RECENT_SHOWN } ?: recent.getOrNull(index - 1)
                                val cross = next?.let(crosses::get)
                                if (cross != null) runCatching { cross.requestFocus() } else onEmpty()
                                scope.launch {
                                    withFrameNanos { }
                                    onRemove(words)
                                }
                            }
                            .semantics { contentDescription = name },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Close, null, Modifier.size(13.dp), tint = if (crossFocused) arcControlFocusContent(Color.White) else NuvioTheme.colors.TextTertiary)
                    }
                }
            }
        }
    }
}
