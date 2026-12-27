package com.nuvio.tv.ui.screens.sports

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsBaseball
import androidx.compose.material.icons.filled.SportsBasketball
import androidx.compose.material.icons.filled.SportsFootball
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nuvio.tv.R
import com.nuvio.tv.core.sports.Competition
import com.nuvio.tv.core.sports.Competitions
import com.nuvio.tv.core.sports.GamePhase
import com.nuvio.tv.core.sports.LiveRequest
import com.nuvio.tv.core.sports.ScheduleProblem
import com.nuvio.tv.core.sports.ScheduledGame
import com.nuvio.tv.core.sports.ScoreChoices
import com.nuvio.tv.core.sports.SportsEvent
import com.nuvio.tv.core.sports.SportsLink
import com.nuvio.tv.core.sports.SportsTeam
import com.nuvio.tv.core.sports.TableGroup
import com.nuvio.tv.ui.components.EmptyScreenState
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.components.loopsToStart
import com.nuvio.tv.ui.components.rowLoops
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.v2.components.NuvioActionPill
import com.nuvio.tv.ui.v2.components.arcSurfaceColor
import com.nuvio.tv.ui.v2.components.arcTileBorder
import com.nuvio.tv.ui.v2.components.sidebarPageContent

private val CARD_WIDTH = 236.dp
private val CARD_HEIGHT = 132.dp
private val FEATURED_HEIGHT = 184.dp
private val BAND = 30.dp
private val EDGE = 12.dp
private val CARD_SHAPE = RoundedCornerShape(12.dp)

/** What the owner's own sports links offer: what is on, what is coming and the channels. */
@Composable
fun SportsScreen(
    onPlay: (LiveRequest, String?) -> Unit,
    onPlayTwo: () -> Unit,
    onAddLink: () -> Unit,
    viewModel: SportsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val play by viewModel.play.collectAsStateWithLifecycle()
    LaunchedEffect(play) {
        val next = play ?: return@LaunchedEffect
        viewModel.played()
        if (next.second != null) onPlayTwo() else onPlay(next.request, next.artwork)
    }
    val addLink by androidx.compose.runtime.rememberUpdatedState(onAddLink)
    LifecycleResumeEffect(viewModel) {
        viewModel.shown()
        onPauseOrDispose { viewModel.hidden() }
    }
    SportsPage(
        state = state,
        comeBackTo = viewModel.lastFocused,
        actions = remember(viewModel) {
            SportsActions(
                onFocused = { viewModel.lastFocused = it }, onOpen = viewModel::open, onRefresh = { viewModel.refresh() }, onAddLink = { addLink() },
                onRemove = viewModel::remove, onFollow = viewModel::follow, onShowLeague = viewModel::showLeague, onHideScores = viewModel::hideScores,
                onPair = viewModel::pairWith, table = viewModel::table
            )
        }
    )
}

/** What the page can ask for. */
internal class SportsActions(
    val onFocused: (String) -> Unit = {},
    val onOpen: (SportsEvent) -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onAddLink: () -> Unit = {},
    val onRemove: (SportsLink) -> Unit = {},
    val onFollow: (SportsTeam, Boolean) -> Unit = { _, _ -> },
    val onShowLeague: (Competition, Boolean) -> Unit = { _, _ -> },
    val onHideScores: (Boolean) -> Unit = {},
    val onPair: (SportsEvent?) -> Unit = {},
    val table: suspend (Competition) -> List<TableGroup>? = { null }
)

@Composable
internal fun SportsPage(
    state: SportsUiState,
    comeBackTo: String?,
    actions: SportsActions
) {
    var filter by remember { mutableStateOf<SportsFilter>(SportsFilter.All) }
    val rows = remember(state.rows, state.games, state.choices, filter) { pageRows(state, filter) }
    val featured = remember(state.games, state.choices, filter) { featuredGames(state, filter) }
    val gamesMissing = state.games.isEmpty() && state.gamesProblem != null
    val side = NuvioTheme.spacing.screen.overscanHorizontal
    val target = remember { FocusRequester() }
    val targetId = remember(rows.isEmpty()) {
        comeBackTo?.takeIf { id -> rows.any { row -> row.cards.any { it.id == id } } }
            ?: comeBackTo?.takeIf { id -> id.startsWith(FEATURED) && featured.any { FEATURED + it.id == id } }
            ?: featured.firstOrNull()?.let { FEATURED + it.id } ?: rows.firstOrNull()?.cards?.firstOrNull()?.id
    }
    var pageFocused by remember { mutableStateOf(false) }
    var showLinks by remember { mutableStateOf(false) }
    var showScores by remember { mutableStateOf(false) }
    var showTables by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf<PageCard?>(null) }
    var table by remember { mutableStateOf<Competition?>(null) }
    // The first card once there is one, unless the viewer is still in the menu; after a game the card it was opened from.
    val column = rememberLazyListState()
    LaunchedEffect(targetId) {
        if (targetId == null || !(pageFocused || comeBackTo != null)) return@LaunchedEffect
        val row = rows.indexOfFirst { row -> row.cards.any { it.id == targetId } }
        // A row further down has to be there before its card can take focus.
        if (row > 0 && column.layoutInfo.visibleItemsInfo.none { it.key == rows[row].key }) column.scrollToItem(row + listOfNotNull(featured.firstOrNull(), state.pairing, state.notPlaying, state.gamesProblem.takeIf { gamesMissing }).size + 1)
        target.requestFocusAfterFrames()
    }

    Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).onFocusChanged { pageFocused = it.hasFocus }) {
        LazyColumn(
            modifier = Modifier.sidebarPageContent().fillMaxSize(),
            state = column,
            contentPadding = PaddingValues(vertical = NuvioTheme.spacing.screen.overscanVertical),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            item(key = "top") {
                SportsChips(state, filter, side, onFilter = { filter = it }, onScores = { showScores = true }, onTables = { showTables = true },
                    onLinks = { showLinks = true }, onRefresh = actions.onRefresh)
            }
            // With no games at all the reason must not hide under all that the links offer.
            if (gamesMissing) state.gamesProblem?.let { problem -> item(key = "games") { Note(stringResource(problemText(problem)), side) } }
            state.pairing?.let { first -> item(key = "pair") { Note(stringResource(R.string.sports_two_picking, first.title), side) } }
            state.notPlaying?.let { title -> item(key = "not") { Note(stringResource(R.string.sports_nothing_plays, title), side) } }
            if (featured.isNotEmpty()) item(key = "featured") {
                FeaturedGames(
                    featured, state, startWith = targetId, modifier = Modifier.padding(horizontal = side)
                        .then(if (targetId?.startsWith(FEATURED) == true) Modifier.focusRequester(target) else Modifier),
                    onFocused = { actions.onFocused(FEATURED + it.id) }, onAsk = { asked = it }, onOpen = actions.onOpen
                )
            }
            items(rows, key = { it.key }) { row ->
                SportsRowOfCards(row, state, targetId, target, side, actions.onFocused, onAsk = { asked = it }, onOpen = actions.onOpen)
            }
            if (rows.isNotEmpty()) item(key = "hint") { Note(stringResource(R.string.sports_hint), side) }
            if (rows.isEmpty()) item(key = "empty") {
                if (state.waiting.isNotEmpty()) Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                else EmptyScreenState(
                    title = stringResource(R.string.sports_empty_title),
                    subtitle = stringResource(R.string.sports_empty_body),
                    icon = Icons.Default.SportsSoccer,
                    height = 320.dp
                )
            }
            if (!gamesMissing) state.gamesProblem?.let { problem -> item(key = "games") { Note(stringResource(problemText(problem)), side) } }
            if (state.unreachable.isNotEmpty()) item(key = "down") { Note(stringResource(R.string.sports_unreachable, state.unreachable.joinToString()), side) }
            if (state.nothing.isNotEmpty()) item(key = "nothing") { Note(stringResource(R.string.sports_link_nothing, state.nothing.joinToString()), side) }
            if (state.cut.isNotEmpty()) item(key = "cut") {
                Note(stringResource(R.string.sports_list_cut, state.cut.joinToString(), com.nuvio.tv.core.sports.PLAYLIST_LIMIT), side)
            }
        }
    }
    if (showLinks) SportsLinksDialog(state.links, onAddLink = { showLinks = false; actions.onAddLink() }, onRemove = actions.onRemove, onDismiss = { showLinks = false })
    if (showScores) ScoresDialog(state, actions, onDismiss = { showScores = false })
    if (showTables) TablesDialog(state.games.map { it.competition }, onPick = { showTables = false; table = it }, onDismiss = { showTables = false })
    if (state.pairing != null) BackHandler { actions.onPair(null) }
    asked?.let { card ->
        val pair = card.event?.let { event -> { asked = null; actions.onPair(event) } }
        val game = card.game ?: return@let EventDialog(card.event?.title.orEmpty(), { asked = null; card.event?.let(actions.onOpen) }, pair ?: {}, { asked = null })
        GameDialog(
            game, card.event, state.choices, onWatch = { asked = null; card.event?.let(actions.onOpen) }, onPair = pair, onFollow = actions.onFollow,
            onTable = { asked = null; table = Competitions.of(game.competition) }, onDismiss = { asked = null }
        )
    }
    table?.let { TableDialog(it, actions.table, onDismiss = { table = null }) }
}

private fun problemText(problem: ScheduleProblem): Int = when (problem) {
    ScheduleProblem.NO_KEY, ScheduleProblem.REFUSED -> R.string.sports_key_refused
    ScheduleProblem.USED_UP -> R.string.sports_key_used_up
    ScheduleProblem.UNREACHABLE -> R.string.sports_scores_unreachable
}

@Composable
private fun SportsRowOfCards(
    row: PageRow,
    state: SportsUiState,
    targetId: String?,
    target: FocusRequester,
    side: androidx.compose.ui.unit.Dp,
    onFocused: (String) -> Unit,
    onAsk: (PageCard) -> Unit,
    onOpen: (SportsEvent) -> Unit
) {
    val at = remember(targetId) { row.cards.indexOfFirst { it.id == targetId } }
    // A row far to the right has to be there before its card can take focus.
    val list = rememberLazyListState(initialFirstVisibleItemIndex = at.coerceAtLeast(0))
    val first = remember { FocusRequester() }
    val entry = remember { FocusRequester() }
    var focused by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(at) }
    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
        RowHead(row, side)
        LazyRow(
            Modifier.fillMaxWidth()
                .loopsToStart(list, focused = { focused }, count = { row.cards.size }, first = { first })
                // Up and Down come in on the card the row was left at, or its first, not on the one that happens to stand there.
                .focusProperties { onEnter = { runCatching { entry.requestFocus() } } }.focusGroup(),
            state = list,
            contentPadding = PaddingValues(horizontal = side),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            itemsIndexed(row.cards, key = { _, card -> card.id }) { index, card ->
                val opening = state.opening != null && state.opening == card.event?.id
                SportsCard(
                    onFocused = { focused = index; onFocused(card.id) },
                    onClick = { if (card.event != null) onOpen(card.event) else onAsk(card) },
                    onLongClick = { onAsk(card) },
                    modifier = (if (index == 0) Modifier.focusRequester(first) else Modifier)
                        .then(if (index == focused.coerceIn(0, row.cards.lastIndex)) Modifier.focusRequester(entry) else Modifier)
                        .then(if (card.id == targetId) Modifier.focusRequester(target) else Modifier)
                ) { fill -> if (card.game != null) GameFace(card, card.game, state.choices, opening) else card.event?.let { EventFace(it, card.live, opening, fill) } }
            }
        }
    }
}

private val LIVE_RED = Color(0xFFD6403A)
private val SOON_BLUE = Color(0xFF2F66C8)
private val CARD_FILL = Color(0xFF14171F)
private val CHIP_FILL = Color(0xFF2E333D)
/** Over the two team colours, so that the points read on any of them. */
private val SCORE_FILL = Color(0x73000000)
private val QUIET = Color(0xFFA6ACB8)

/** What to show: everything, the followed teams or one sport; and the ways to choose and to look things up. */
@Composable
private fun SportsChips(
    state: SportsUiState, filter: SportsFilter, side: androidx.compose.ui.unit.Dp, onFilter: (SportsFilter) -> Unit,
    onScores: () -> Unit, onTables: () -> Unit, onLinks: () -> Unit, onRefresh: () -> Unit
) {
    val live = remember(state.rows, state.games) { pageRows(state).firstOrNull { it.key == "live" }?.cards?.size ?: 0 }
    val sports = remember(state.games) { sportsShown(state) }
    Row(Modifier.fillMaxWidth().padding(start = side), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.nav_sports), color = NuvioTheme.colors.TextPrimary, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
        LazyRow(
            Modifier.weight(1f).focusRestorer().focusGroup(),
            contentPadding = PaddingValues(start = NuvioTheme.spacing.lg, end = side),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item(key = "all") {
                val all = stringResource(R.string.sports_all)
                Chip(if (live > 0) stringResource(R.string.sports_all_live, live) else all, Icons.Default.GridView, filter == SportsFilter.All) { onFilter(SportsFilter.All) }
            }
            if (state.choices.teams.isNotEmpty() && state.games.isNotEmpty()) item(key = "mine") {
                Chip(stringResource(R.string.sports_mine), Icons.Default.Star, filter == SportsFilter.Mine) { onFilter(SportsFilter.Mine) }
            }
            items(if (sports.size > 1) sports else emptyList(), key = { "sport:$it" }) { sport ->
                val picked = filter == SportsFilter.Sport(sport)
                NuvioActionPill({ onFilter(if (picked) SportsFilter.All else SportsFilter.Sport(sport)) }, selected = picked) {
                    Icon(sportIcon(sport), stringResource(sportName(sport)), Modifier.size(20.dp))
                }
            }
            item(key = "choose") { Chip(stringResource(R.string.sports_choose), Icons.Default.Tune, false, onScores) }
            if (state.games.isNotEmpty()) item(key = "tables") { Chip(stringResource(R.string.sports_tables), Icons.Default.EmojiEvents, false, onTables) }
            item(key = "links") { Chip(stringResource(R.string.sports_links), Icons.Default.Link, false, onLinks) }
            item(key = "refresh") { Chip(stringResource(R.string.sports_refresh), Icons.Default.Refresh, false, onRefresh) }
        }
    }
}

@Composable
private fun Chip(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) = NuvioActionPill(onClick, selected = selected) {
    Icon(icon, null, Modifier.size(18.dp))
    Spacer(Modifier.width(NuvioTheme.spacing.sm))
    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
}

private fun sportIcon(sport: String?): ImageVector = when (sport) {
    "american-football" -> Icons.Default.SportsFootball
    "nba" -> Icons.Default.SportsBasketball
    "baseball" -> Icons.Default.SportsBaseball
    Competition.SOCCER -> Icons.Default.SportsSoccer
    else -> Icons.Default.LiveTv
}

private fun sportName(sport: String): Int = when (sport) {
    "american-football" -> R.string.sports_football
    "nba" -> R.string.sports_basketball
    "baseball" -> R.string.sports_baseball
    else -> R.string.sports_soccer
}

/** One large game in its two teams' colours; Left and Right go through the others. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FeaturedGames(
    cards: List<PageCard>, state: SportsUiState, startWith: String?, modifier: Modifier,
    onFocused: (PageCard) -> Unit, onAsk: (PageCard) -> Unit, onOpen: (SportsEvent) -> Unit
) {
    var shownId by remember { mutableStateOf(cards.firstOrNull { FEATURED + it.id == startWith }?.id ?: cards.first().id) }
    val at = cards.indexOfFirst { it.id == shownId }.coerceAtLeast(0)
    val card = cards[at]
    val game = card.game ?: return
    val (first, second) = sides(game)
    Surface(
        onClick = { if (card.event != null) onOpen(card.event) else onAsk(card) },
        onLongClick = { onAsk(card) },
        modifier = modifier.fillMaxWidth().height(FEATURED_HEIGHT).onFocusChanged { if (it.isFocused) onFocused(card) }
            .onPreviewKeyEvent { event ->
                val next = when (event.key) {
                    Key.DirectionRight -> at + 1
                    Key.DirectionLeft -> at - 1
                    else -> return@onPreviewKeyEvent false
                }
                val loops = event.key == Key.DirectionRight && rowLoops(at, cards.size, held = event.nativeKeyEvent.repeatCount > 0)
                val there = (if (loops) cards.first() else cards.getOrNull(next)) ?: return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) {
                    shownId = there.id
                    onFocused(there)
                }
                true
            },
        shape = ClickableSurfaceDefaults.shape(CARD_SHAPE),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(containerColor = CARD_FILL, focusedContainerColor = CARD_FILL, contentColor = Color.White, focusedContentColor = Color.White),
        border = ClickableSurfaceDefaults.border(border = arcTileBorder(CARD_SHAPE), focusedBorder = Border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = CARD_SHAPE))
    ) {
        val left = rememberTeamColour(first.first.logo)
        val right = rememberTeamColour(second.first.logo)
        Box(Modifier.fillMaxSize().drawBehind {
            val half = size.width / 2
            drawRect(Brush.horizontalGradient(listOf(left, lerp(left, Color.Black, .45f)), 0f, half), size = Size(half, size.height))
            drawRect(Brush.horizontalGradient(listOf(lerp(right, Color.Black, .45f), right), half, size.width), Offset(half, 0f), Size(half, size.height))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .6f)), size.height * .6f, size.height))
        }.padding(horizontal = 24.dp, vertical = 16.dp)) {
            PhaseBadge(game, Modifier.align(Alignment.TopStart))
            Icon(sportIcon(Competitions.of(game.competition)?.sport), null, Modifier.align(Alignment.TopEnd).size(28.dp), tint = Color.White)
            Row(Modifier.align(Alignment.Center).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TeamLogo(first.first.logo, 64.dp)
                Text(first.first.short, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val known = first.second != null && second.second != null && !state.choices.hideScores
                Text(
                    if (known) "${first.second} \u2013 ${second.second}" else stringResource(R.string.sports_versus),
                    Modifier.background(SCORE_FILL, RoundedCornerShape(10.dp)).padding(horizontal = 20.dp, vertical = 6.dp),
                    color = Color.White, style = MaterialTheme.typography.headlineMedium, maxLines = 1
                )
                Text(second.first.short, Modifier.weight(1f), color = Color.White, textAlign = TextAlign.End, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                TeamLogo(second.first.logo, 64.dp)
            }
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val opening = state.opening != null && state.opening == card.event?.id
                Text(
                    if (opening) stringResource(R.string.sports_opening)
                    else listOfNotNull(Competitions.of(game.competition)?.name, gameLine(game, state.choices), card.event?.title ?: stringResource(R.string.sports_no_link)).joinToString("  \u00B7  "),
                    Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (cards.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(cards.size) { Box(Modifier.size(7.dp).background(if (it == at) Color.White else Color(0xFF8D8D94), CircleShape)) }
                }
            }
        }
    }
}

@Composable
private fun RowHead(row: PageRow, side: androidx.compose.ui.unit.Dp) = Row(
    Modifier.fillMaxWidth().padding(horizontal = side), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
) {
    val (title, note, dot) = when (val title = row.title) {
        PageRowTitle.Live -> Triple(stringResource(R.string.sports_live), stringResource(R.string.sports_live_note), LIVE_RED)
        PageRowTitle.Soon -> Triple(stringResource(R.string.sports_soon), stringResource(R.string.sports_from_links), SOON_BLUE)
        is PageRowTitle.Named -> Triple(
            title.name ?: stringResource(R.string.sports_other),
            stringResource(if (row.key.startsWith("games:")) R.string.sports_games_note else R.string.sports_from_links),
            if (row.key.startsWith("games:")) SOON_BLUE else QUIET
        )
    }
    Box(Modifier.size(9.dp).background(dot, CircleShape))
    Text(title, Modifier.weight(1f), color = NuvioTheme.colors.TextPrimary, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(note, color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1)
}

@Composable
private fun Badge(text: String, fill: Color, dot: Boolean, modifier: Modifier = Modifier) = Row(
    modifier.background(fill, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
) {
    if (dot) Box(Modifier.size(5.dp).background(Color.White, CircleShape))
    Text(text, color = Color.White, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), maxLines = 1)
}

@Composable
private fun PhaseBadge(game: ScheduledGame, modifier: Modifier = Modifier) = when (game.phase) {
    GamePhase.ON -> Badge(stringResource(R.string.sports_live_mark).uppercase(), LIVE_RED, true, modifier)
    GamePhase.OVER -> Badge(stringResource(R.string.sports_final).uppercase(), CHIP_FILL, false, modifier)
    GamePhase.OFF -> Badge(stringResource(R.string.sports_off_mark).uppercase(), CHIP_FILL, false, modifier)
    GamePhase.COMING -> Badge(dayWord(game.startsAt), CHIP_FILL, false, modifier)
}

@Composable
private fun dayWord(startsAt: Long): String {
    val context = LocalContext.current
    val today = stringResource(R.string.sports_today)
    val tomorrow = stringResource(R.string.sports_tomorrow)
    return remember(startsAt, today) {
        when {
            DateUtils.isToday(startsAt) -> today
            DateUtils.isToday(startsAt - DateUtils.DAY_IN_MILLIS) -> tomorrow
            else -> DateUtils.formatDateTime(context, startsAt, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY)
        }.uppercase()
    }
}

/** The top line of a card: whose game or which group it is, and where it stands. */
@Composable
private fun FaceHead(icon: ImageVector, label: String, badge: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().height(BAND).padding(start = EDGE, end = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
) {
    Icon(icon, null, Modifier.size(14.dp), tint = QUIET)
    Text(label, Modifier.weight(1f), color = QUIET, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    badge()
}

/** The bottom line: when, and what of the owner's links shows it. */
@Composable
private fun FaceFoot(line: String, chip: String?) = Row(
    Modifier.fillMaxWidth().height(BAND).padding(start = EDGE, end = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
) {
    Text(line, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (chip != null) Text(chip, Modifier.widthIn(max = 104.dp).background(CHIP_FILL, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
        color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Both teams in their colours with their points, and where the game stands. */
@Composable
private fun GameFace(card: PageCard, game: ScheduledGame, choices: ScoreChoices, opening: Boolean) {
    val competition = Competitions.of(game.competition)
    Column(Modifier.fillMaxSize()) {
        FaceHead(sportIcon(competition?.sport), competition?.name.orEmpty()) { PhaseBadge(game) }
        val sides = sides(game)
        val most = sides.mapNotNull { it.second }.maxOrNull()
        sides.forEach { (team, points) ->
            val colour = rememberTeamColour(team.logo)
            Row(
                Modifier.fillMaxWidth().weight(1f).drawBehind { drawRect(Brush.horizontalGradient(listOf(colour, CARD_FILL))) }.padding(horizontal = EDGE),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
            ) {
                TeamLogo(team.logo, 22.dp)
                if (team.key in choices.teams) Icon(Icons.Default.Star, null, Modifier.size(12.dp), tint = Color.White)
                Text(team.short, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (points != null && !choices.hideScores) Text(
                    "$points", color = if (points == most) Color.White else QUIET, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
        FaceFoot(if (opening) stringResource(R.string.sports_opening) else gameLine(game, choices), card.event?.title ?: stringResource(R.string.sports_no_link_short))
    }
}

/** Something a link offers that is no game of the schedule. Its own picture fills the card when it has the card's shape. */
@Composable
private fun EventFace(event: SportsEvent, live: Boolean, opening: Boolean, fill: Color) {
    var filled by remember(event.artwork) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(vertical = if (filled) 0.dp else BAND).background(arcSurfaceColor(Color(0xFF1E232D)))) {
            Artwork(event, fill, filled) { filled = it }
        }
        if (filled) {
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .85f)), size.height * .5f, size.height)) })
            if (live) Badge(stringResource(R.string.sports_live_mark).uppercase(), LIVE_RED, true, Modifier.align(Alignment.TopEnd).padding(6.dp))
        } else FaceHead(sportIcon(null), event.group ?: event.source.name) {
            // Without a time nothing is known: it may be a channel that is always on, or a game days away.
            if (live) Badge(stringResource(R.string.sports_live_mark).uppercase(), LIVE_RED, true)
            else event.startsAt?.let { Badge(dayWord(it), CHIP_FILL, false) }
        }
        Box(Modifier.align(Alignment.BottomStart)) {
            FaceFoot(if (opening) stringResource(R.string.sports_opening) else event.title, if (live) null else startText(event.startsAt))
        }
    }
}

/** Says nothing that gives a result away when scores are hidden. */
@Composable
internal fun gameLine(game: ScheduledGame, choices: ScoreChoices): String = when (game.phase) {
    GamePhase.COMING -> startText(game.startsAt).orEmpty()
    GamePhase.ON -> if (game.minute != null && !choices.hideScores) stringResource(R.string.sports_minute, game.minute)
        else game.period?.let { periodText(game.competition, it) } ?: stringResource(R.string.sports_live_mark)
    GamePhase.OVER -> stringResource(R.string.sports_final)
    GamePhase.OFF -> stringResource(R.string.sports_off)
}

/** College basketball plays two halves, the others four quarters. */
@Composable
private fun periodText(competition: String, period: Int): String {
    val halves = competition == Competitions.CBB.id
    val names = stringArrayResource(if (halves) R.array.sports_halves else R.array.sports_quarters)
    return names.getOrNull(period - 1) ?: stringResource(R.string.sports_overtime)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SportsCard(
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier,
    face: @Composable (Color) -> Unit
) {
    val fill = CARD_FILL
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier.size(CARD_WIDTH, CARD_HEIGHT).onFocusChanged { if (it.isFocused) onFocused() },
            shape = ClickableSurfaceDefaults.shape(CARD_SHAPE),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = fill, focusedContainerColor = fill,
                contentColor = NuvioTheme.colors.TextPrimary, focusedContentColor = NuvioTheme.colors.TextPrimary
            ),
            border = ClickableSurfaceDefaults.border(
                border = arcTileBorder(CARD_SHAPE),
                focusedBorder = Border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = CARD_SHAPE)
            )
        ) {
            face(fill)
        }
}

/** A picture of the game in the card's own shape; a badge or a banner would lose its edges. */
internal fun fillsCard(width: Float, height: Float): Boolean = width / height in 1.5f..2.1f

@Composable
private fun Artwork(event: SportsEvent, fill: Color, filled: Boolean, onFills: (Boolean) -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Under the picture, so that a channel whose logo is gone still says what it is.
        Text(event.title, Modifier.padding(12.dp), color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (event.artwork != null) {
            val request = remember(event.artwork) {
                ImageRequest.Builder(context).data(event.artwork)
                    .size(with(density) { CARD_WIDTH.roundToPx() }, with(density) { CARD_HEIGHT.roundToPx() })
                    .crossfade(false).build()
            }
            var loaded by remember(event.artwork) { mutableStateOf(false) }
            AsyncImage(
                model = request, contentDescription = null, contentScale = if (filled) ContentScale.Crop else ContentScale.Fit,
                onSuccess = {
                    loaded = true
                    onFills(fillsCard(it.result.image.width.toFloat(), it.result.image.height.toFloat()))
                },
                modifier = Modifier.fillMaxSize().then(if (loaded) Modifier.background(fill) else Modifier).padding(if (filled) 0.dp else 10.dp)
            )
        }
    }
}

@Composable
private fun startText(startsAt: Long?): String? {
    val context = LocalContext.current
    return remember(startsAt) {
        startsAt?.let {
            val time = DateFormat.getTimeFormat(context).format(java.util.Date(it))
            if (DateUtils.isToday(it)) time
            else DateUtils.formatDateTime(context, it, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH) + ", " + time
        }
    }
}

@Composable
private fun Note(text: String, side: androidx.compose.ui.unit.Dp) =
    Text(text, Modifier.padding(horizontal = side), color = NuvioTheme.colors.TextSecondary, style = MaterialTheme.typography.bodyMedium)

@Composable
internal fun Pill(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    NuvioActionPill(onClick, modifier) { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1) }

@Composable
internal fun SportsLinksDialog(links: List<SportsLink>, onAddLink: () -> Unit, onRemove: (SportsLink) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.sports_links), subtitle = stringResource(R.string.sports_links_body)) {
        Pill(stringResource(R.string.sports_add), onAddLink, Modifier.focusRequester(first))
        LazyColumn(Modifier.height(240.dp), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            items(links, key = { it.url }) { link ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(link.name, Modifier.weight(1f), color = NuvioTheme.colors.TextPrimary, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Pill(stringResource(R.string.sports_remove), { onRemove(link) })
                }
            }
        }
    }
}
