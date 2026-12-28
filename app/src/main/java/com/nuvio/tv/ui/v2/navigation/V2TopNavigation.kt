package com.nuvio.tv.ui.v2.navigation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.DrawerItem
import com.nuvio.tv.LocalContentFocusRequester
import com.nuvio.tv.LocalSidebarExpanded
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.home.HomeShelf
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.rememberRawSvgPainter
import com.nuvio.tv.ui.v2.components.AvatarModel
import com.nuvio.tv.ui.v2.components.NuvioAvatar
import java.util.Date

/** Changes with the page. Not a static one: that would rebuild the whole app whenever a title opens or closes. */
val LocalV2TopChrome = compositionLocalOf { false }

private val TopItemShape = CircleShape
private val TopMenuHeight = 44.dp

/** What the menu takes from a page. Home has none taken: its artwork runs to the top edge, behind the menu. */
private val TopMenuSpace = 64.dp
private val SelectedFill = Color(0xFF55565C)
private val FocusedFill = Color(0xFFF2F2F2)
private val PlainText = Color(0xFFE6E6E6)
private const val OPENING_NANOS = 1_500_000_000L

/** The menu over the page: the profile at the left, Search and the pages in the middle, Settings and the clock at the right. */
@Composable
@OptIn(ExperimentalTvMaterial3Api::class)
fun V2TopNavigation(
    navigationContent: @Composable (Boolean) -> Unit,
    currentRoute: String?,
    rootRoutes: Set<String>,
    items: List<DrawerItem>,
    selectedRoute: String?,
    profile: AvatarModel?,
    onNavigate: (String) -> Unit,
    onSwitchProfile: () -> Unit,
    onExit: () -> Unit
) {
    val visible = currentRoute in rootRoutes
    val contentFocus = remember { FocusRequester() }
    val menu = remember(items) { TopMenuModel.of(items, Screen.Settings.route, Screen.Search.route) }
    val routes = items.map { it.route }
    val routeFocus = remember(routes) { routes.associateWith { FocusRequester() } }
    var navFocused by remember { mutableStateOf(false) }
    // The page just picked in the menu, until it has taken focus.
    var opening by remember { mutableStateOf<String?>(null) }
    // A title covers the menu and belongs to none of its items. The menu stays as it was: marking nothing for that long would
    // build its items again at the very moment the title opens, and once more when it closes.
    val marked = remember { arrayOf(selectedRoute) }
    if (visible) marked[0] = selectedRoute
    val entry by rememberUpdatedState(topMenuEntryRoute(routes, selectedRoute)?.let { routeFocus[it] })
    val focusMenu: () -> Unit = remember { { entry?.requestFocus() } }
    // The same two for as long as the menu lives, so that a new page changes the two items it concerns and not all of them.
    val navigate by rememberUpdatedState(onNavigate)
    val switchProfile by rememberUpdatedState(onSwitchProfile)
    val open: (String) -> Unit = remember {
        {
            navigate(it)
            opening = it
        }
    }
    val openProfiles: () -> Unit = remember { { switchProfile() } }

    // Destination BackHandlers are composed later and retain priority for sheets/settings.
    BackHandler(enabled = visible) {
        if (navFocused) onExit() else focusMenu()
    }
    LaunchedEffect(opening, currentRoute) {
        if (opening == null) return@LaunchedEffect
        // The page left behind fades out first and gives its focus back to the menu when it goes, so hand focus over
        // until it stays. Any press ends it: from then on the viewer decides.
        val start = withFrameNanos { it }
        while (withFrameNanos { it } - start < OPENING_NANOS) {
            if (currentRoute == opening && navFocused) contentFocus.requestFocus()
        }
        opening = null
    }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyDown) opening = null
        false
    }) {
        Box(Modifier.fillMaxSize().padding(top = if (visible && !HomeShelf.isShelfRoute(currentRoute)) TopMenuSpace else 0.dp)
            .focusRequester(contentFocus)
            // A page opened from the menu starts afresh: what was focused on the page before it is gone.
            .then(if (opening == null) Modifier.focusRestorer() else Modifier)
            .focusGroup()) {
            CompositionLocalProvider(LocalContentFocusRequester provides contentFocus,
                LocalSidebarExpanded provides navFocused,
                LocalV2TopChrome provides visible) {
                navigationContent(true)
            }
        }
        // Built once and then only taken off the screen: a page that closes under the menu has enough to do.
        val wasShown = remember { booleanArrayOf(false) }
        if (visible) wasShown[0] = true
        val focusManager = LocalFocusManager.current
        LaunchedEffect(visible) { if (!visible && navFocused) focusManager.clearFocus(force = true) }
        val seen = rememberUpdatedState(visible)
        val onFocused: (Boolean) -> Unit = remember { { navFocused = it } }
        if (wasShown[0]) TopMenu(seen, menu, marked[0], profile, routeFocus, contentFocus, open, openProfiles, focusMenu, onFocused)
    }
}

/** By itself, so that a page opening over it builds none of it again. */
@Composable
private fun TopMenu(
    seen: State<Boolean>,
    menu: TopMenuModel,
    selectedRoute: String?,
    profile: AvatarModel?,
    routeFocus: Map<String, FocusRequester>,
    contentFocus: FocusRequester,
    open: (String) -> Unit,
    openProfiles: () -> Unit,
    focusMenu: () -> Unit,
    onFocused: (Boolean) -> Unit
) {
    Box(Modifier
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) { if (seen.value) placeable.place(0, 0) }
        }
        .fillMaxWidth().padding(horizontal = 36.dp, vertical = 10.dp)
        .onFocusChanged { onFocused(it.hasFocus) }
        // Up lands on the open page's item, not on whichever one is right above. Set here and not as the page's
        // exit, which the page's own focus memory replaces.
        .focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Up) focusMenu() } }
        .focusGroup()) {
        if (profile != null) {
            TopMenuButton(
                selected = false, contentFocus = contentFocus, onClick = openProfiles,
                modifier = Modifier.align(Alignment.CenterStart),
                padding = PaddingValues(start = 4.dp, top = 4.dp, end = 6.dp, bottom = 4.dp)
            ) {
                NuvioAvatar(profile, 28.dp, description = profile.name)
                Icon(Icons.Default.ArrowDropDown, null, Modifier.size(20.dp))
            }
        }
        Row(Modifier.align(Alignment.Center).height(TopMenuHeight),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            menu.search?.let { item ->
                TopMenuButton(
                    selected = item.route == selectedRoute,
                    contentFocus = contentFocus,
                    onClick = { open(item.route) },
                    modifier = Modifier.focusRequester(routeFocus.getValue(item.route)),
                    padding = PaddingValues(8.dp)
                ) { TopMenuIcon(item, item.label, 22.dp) }
            }
            menu.words.forEach { item ->
                TopMenuButton(
                    selected = item.route == selectedRoute,
                    contentFocus = contentFocus,
                    onClick = { open(item.route) },
                    modifier = Modifier.focusRequester(routeFocus.getValue(item.route))
                ) { Text(item.label, style = NuvioTheme.textStyles.nav, maxLines = 1) }
            }
        }
        Row(Modifier.align(Alignment.CenterEnd).height(TopMenuHeight),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            com.nuvio.tv.ui.components.PrivateViewingMark(Modifier.padding(end = 4.dp))
            menu.settings?.let { item ->
                TopMenuButton(
                    selected = item.route == selectedRoute,
                    contentFocus = contentFocus,
                    onClick = { open(item.route) },
                    modifier = Modifier.focusRequester(routeFocus.getValue(item.route)),
                    padding = PaddingValues(9.dp)
                ) { TopMenuIcon(item, item.label, 18.dp) }
            }
            TopMenuClock(Modifier.padding(start = 6.dp))
        }
    }
}

/** One menu item: plain, on a grey pill for the open page, on a white one while focused. */
@Composable
@OptIn(ExperimentalTvMaterial3Api::class)
private fun TopMenuButton(
    selected: Boolean,
    contentFocus: FocusRequester,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 7.dp),
    content: @Composable RowScope.() -> Unit
) {
    Button(
        onClick = onClick,
        modifier = modifier.focusProperties { down = contentFocus }
            .semantics { this.selected = selected },
        shape = ButtonDefaults.shape(TopItemShape),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        contentPadding = padding,
        colors = ButtonDefaults.colors(
            containerColor = if (selected) SelectedFill else Color.Transparent,
            focusedContainerColor = FocusedFill,
            contentColor = if (selected) Color.White else PlainText,
            focusedContentColor = Color.Black
        ),
        content = content
    )
}

@Composable
private fun TopMenuIcon(item: DrawerItem, description: String?, size: Dp) {
    when {
        item.icon != null -> Icon(item.icon, description, Modifier.size(size))
        item.iconRes != null -> Icon(rememberRawSvgPainter(item.iconRes, size), description, Modifier.size(size))
    }
}

/** The time in the device's own 12 or 24 hour form, kept right by the system's minute tick. */
@Composable
private fun TopMenuClock(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(Date()) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                now = Date()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    Text(
        DateFormat.getTimeFormat(context).format(now),
        modifier,
        color = NuvioTheme.colors.TextPrimary,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 1
    )
}
