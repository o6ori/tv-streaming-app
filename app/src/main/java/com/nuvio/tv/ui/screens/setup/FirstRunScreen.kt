package com.nuvio.tv.ui.screens.setup

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.setup.FirstRunMark
import com.nuvio.tv.core.setup.FirstRunState
import com.nuvio.tv.core.setup.FirstRunStatus
import com.nuvio.tv.core.setup.FirstRunStep
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.screens.settings.DebridSettingsContent
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.theme.NuvioTheme

internal object FirstRunTags {
    const val SCREEN = "first_run"
    const val BAR = "first_run_bar"
    const val DO = "first_run_do"
    const val SKIP = "first_run_skip"
    const val HOME = "first_run_home"
}

/** One instance for the page and for the bar on Home. */
@Composable
private fun firstRunViewModel(): FirstRunViewModel = hiltViewModel(LocalContext.current as ComponentActivity)

/** Opens the first run once Home is up, so that every way out of it ends there. */
@Composable
fun FirstRunHost(navController: NavHostController, route: String?) {
    val state by firstRunViewModel().state.collectAsStateWithLifecycle()
    var opened by rememberSaveable { mutableStateOf(false) }
    val open = !opened && state?.progress?.status == FirstRunStatus.RUNNING && route == Screen.Home.route
    LaunchedEffect(open) {
        if (!open) return@LaunchedEffect
        opened = true
        navController.navigate(Screen.FirstRun.route) { launchSingleTop = true }
    }
}

@Composable
fun FirstRunScreen(navController: NavHostController) {
    val viewModel = firstRunViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val leave = {
        viewModel.leave()
        navController.popBackStack(Screen.Home.route, inclusive = false)
        Unit
    }
    BackHandler(onBack = leave)
    FirstRunContent(
        state = state,
        onDo = { step ->
            when (step) {
                // These show for themselves whether they were done; an unfinished one is offered again.
                FirstRunStep.SERVICE -> navController.navigate(Screen.FirstRunService.route)
                FirstRunStep.ADDON -> navController.navigate(Screen.AddonManager.route)
                FirstRunStep.PHONE -> { viewModel.done(step); navController.navigate(Screen.PhoneSetup.route) }
                FirstRunStep.TV -> { viewModel.done(step); navController.navigate(Screen.CheckTv.route) }
                FirstRunStep.PLAY -> leave()
            }
        },
        onSkip = viewModel::skip,
        onHome = leave
    )
}

/** The debrid services alone, for typing a key with the remote. */
@Composable
fun FirstRunServiceScreen() {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).padding(horizontal = 64.dp, vertical = 32.dp)) {
        DebridSettingsContent(initialFocusRequester = first)
    }
}

@Composable
internal fun FirstRunContent(state: FirstRunState?, onDo: (FirstRunStep) -> Unit, onSkip: (FirstRunStep) -> Unit, onHome: () -> Unit) {
    val main = remember { FocusRequester() }
    val next = state?.next
    // The rows change with the step; the remote stays on the one that goes on.
    LaunchedEffect(state == null, next) {
        if (state == null) return@LaunchedEffect
        withFrameNanos { }
        runCatching { main.requestFocus() }
    }
    Row(
        modifier = Modifier.fillMaxSize().background(NuvioTheme.colors.Background)
            .padding(horizontal = 64.dp, vertical = 40.dp).testTag(FirstRunTags.SCREEN),
        horizontalArrangement = Arrangement.spacedBy(56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (state == null) return@Row
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(
                painterResource(R.drawable.app_logo_wordmark), stringResource(R.string.app_name),
                Modifier.padding(bottom = 26.dp).height(56.dp)
            )
            Text(
                stringResource(next?.title ?: if (state.facts.addon) R.string.first_run_ready else R.string.first_run_later),
                style = MaterialTheme.typography.headlineMedium,
                color = NuvioTheme.colors.TextPrimary
            )
            Text(
                stringResource(next?.body ?: if (state.facts.addon) R.string.first_run_ready_body else R.string.first_run_later_body),
                style = MaterialTheme.typography.bodyLarge,
                color = NuvioTheme.colors.TextSecondary
            )
            SettingsGroupCard {
                if (next != null) {
                    SettingsActionRow(
                        stringResource(next.action), null, onClick = { onDo(next) },
                        modifier = Modifier.focusRequester(main).testTag(FirstRunTags.DO)
                    )
                    SettingsActionRow(
                        stringResource(R.string.first_run_skip), null, onClick = { onSkip(next) }, trailingIcon = null,
                        modifier = Modifier.testTag(FirstRunTags.SKIP)
                    )
                }
                SettingsActionRow(
                    stringResource(if (next == null) R.string.first_run_home else R.string.first_run_home_now), null, onClick = onHome,
                    trailingIcon = null,
                    modifier = (if (next == null) Modifier.focusRequester(main) else Modifier).testTag(FirstRunTags.HOME)
                )
            }
        }
        Column(modifier = Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            FirstRunStep.entries.forEach { step -> StepLine(step, state.marks.getValue(step), current = step == next) }
        }
    }
}

@Composable
private fun StepLine(step: FirstRunStep, mark: FirstRunMark, current: Boolean) {
    val name = stringResource(step.title)
    val spoken = name + when (mark) {
        FirstRunMark.DONE -> ", " + stringResource(R.string.first_run_done)
        FirstRunMark.SKIPPED -> ", " + stringResource(R.string.first_run_skipped)
        FirstRunMark.OPEN -> ""
    }
    val color = if (current) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }, verticalAlignment = Alignment.CenterVertically) {
        Text(
            when (mark) {
                FirstRunMark.DONE -> "✓"
                FirstRunMark.SKIPPED -> "–"
                FirstRunMark.OPEN -> (step.ordinal + 1).toString()
            },
            modifier = Modifier.width(32.dp), style = MaterialTheme.typography.titleMedium, color = color
        )
        Text(name, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

/**
 * The app under the bar keeps the height of the whole screen and moves down, its last lines leaving at the bottom: Home
 * measures its rows by the screen, and in less room its wide picture would stand beside the row it belongs to.
 */
@Composable
fun UnderFirstRunBar(bar: @Composable () -> Unit, content: @Composable () -> Unit) {
    Layout(contents = listOf(bar, content), modifier = Modifier.fillMaxSize()) { (bars, contents), constraints ->
        val top = bars.map { it.measure(constraints.copy(minHeight = 0)) }
        val app = contents.map { it.measure(constraints) }
        val down = top.sumOf { it.height }
        layout(constraints.maxWidth, constraints.maxHeight) {
            app.forEach { it.place(0, down) }
            top.forEach { it.place(0, 0) }
        }
    }
}

/** What is left, above Home, until one addon can play something. */
@Composable
fun FirstRunBar(navController: NavHostController, onHome: Boolean) {
    val viewModel = firstRunViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val shown = state?.takeIf { it.waitsOnHome && onHome } ?: return
    FirstRunBarContent(shown) { viewModel.comeBack { navController.navigate(Screen.FirstRun.route) { launchSingleTop = true } } }
}

@Composable
internal fun FirstRunBarContent(state: FirstRunState, onContinue: () -> Unit) {
    val left = state.left.map { stringResource(it.title) }
    Row(
        Modifier.fillMaxWidth().background(NuvioTheme.colors.Background).padding(horizontal = 48.dp, vertical = 8.dp).testTag(FirstRunTags.BAR)
    ) {
        SettingsActionRow(
            stringResource(R.string.first_run_bar), left.joinToString("  ·  "), onClick = onContinue,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private val FirstRunStep.title: Int
    get() = when (this) {
        FirstRunStep.PHONE -> R.string.first_run_phone
        FirstRunStep.SERVICE -> R.string.first_run_service
        FirstRunStep.ADDON -> R.string.first_run_addon
        FirstRunStep.TV -> R.string.first_run_tv
        FirstRunStep.PLAY -> R.string.first_run_play
    }

private val FirstRunStep.body: Int
    get() = when (this) {
        FirstRunStep.PHONE -> R.string.first_run_phone_body
        FirstRunStep.SERVICE -> R.string.first_run_service_body
        FirstRunStep.ADDON -> R.string.first_run_addon_body
        FirstRunStep.TV -> R.string.first_run_tv_body
        FirstRunStep.PLAY -> R.string.first_run_play_body
    }

private val FirstRunStep.action: Int
    get() = when (this) {
        FirstRunStep.PHONE -> R.string.first_run_phone_do
        FirstRunStep.SERVICE -> R.string.first_run_service_do
        FirstRunStep.ADDON -> R.string.first_run_addon_do
        FirstRunStep.TV -> R.string.first_run_tv_do
        FirstRunStep.PLAY -> R.string.first_run_play_do
    }
