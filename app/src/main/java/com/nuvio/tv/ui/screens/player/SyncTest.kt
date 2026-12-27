@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.tv.ui.screens.player

import android.content.Context
import android.view.KeyEvent
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.data.local.AudioDelayRouteDataStore
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.ui.components.Text
import com.nuvio.tv.ui.v2.components.SurfaceKind
import com.nuvio.tv.ui.v2.components.arcSurface
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The clip flashes every 2 s, one second in: past half a second the flash and beep of two rounds would be confused.
private const val SYNC_TEST_LIMIT_MS = 500

internal fun syncTestStep(delayMs: Int, later: Boolean): Int =
    (delayMs + if (later) AUDIO_DELAY_STEP_MS else -AUDIO_DELAY_STEP_MS).coerceIn(-SYNC_TEST_LIMIT_MS, SYNC_TEST_LIMIT_MS)

internal suspend fun loadSyncTestDelay(store: AudioDelayRouteDataStore, route: AudioOutputRoute?): Int {
    if (route == null) return 0
    val pcm = store.loadDelayMs(audioDelayClassKey(route.key, AudioDelayFormatClass.PCM))
    return resolveStoredAudioDelayMs(pcm, null, store.loadDelayMs(route.key)).coerceIn(-SYNC_TEST_LIMIT_MS, SYNC_TEST_LIMIT_MS)
}

/** The other sound formats have no value pinned here, so they follow until the viewer sets one for them. */
internal suspend fun saveSyncTestDelay(store: AudioDelayRouteDataStore, route: AudioOutputRoute, delayMs: Int) {
    store.saveDelayMs(route.key, delayMs, audioDelayClassKey(route.key, AudioDelayFormatClass.PCM), emptyMap())
}

@HiltViewModel
internal class SyncTestViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val routes: AudioDelayRouteDataStore,
    private val settings: PlayerSettingsDataStore
) : ViewModel() {
    private val _delayMs = MutableStateFlow<Int?>(null)
    val delayMs: StateFlow<Int?> = _delayMs.asStateFlow()
    private var route: AudioOutputRoute? = null

    fun open() {
        _delayMs.value = null
        viewModelScope.launch {
            route = withContext(Dispatchers.IO) { AudioOutputRouteDetector.detect(context) }
            _delayMs.value = loadSyncTestDelay(routes, route)
        }
    }

    fun step(later: Boolean) {
        _delayMs.value = _delayMs.value?.let { syncTestStep(it, later) }
    }

    fun save() {
        val delay = _delayMs.value ?: return
        val output = route ?: return
        viewModelScope.launch {
            settings.setRememberAudioDelayPerDevice(true)
            saveSyncTestDelay(routes, output, delay)
        }
    }
}

/** A flash and a beep that belong together, played through the same delay the player uses. */
@Composable
internal fun SyncTestDialog(onDismiss: () -> Unit, viewModel: SyncTestViewModel = hiltViewModel()) {
    LaunchedEffect(Unit) { viewModel.open() }
    val delayMs by viewModel.delayMs.collectAsState()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            delayMs?.let { SyncTestClip(it) }
            SyncTestPanel(
                delayMs = delayMs ?: 0,
                onStep = viewModel::step,
                onSave = {
                    viewModel.save()
                    onDismiss()
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp)
            )
        }
    }
}

@Composable
private fun SyncTestClip(delayMs: Int) {
    val context = LocalContext.current
    val delayUs = remember { AtomicLong(delayMs * 1_000L) }
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true
            )
            val clip = MediaItem.fromUri("android.resource://${context.packageName}/${R.raw.sync_test}")
            setMediaSource(
                AudioDelayMediaSource(
                    ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context)).createMediaSource(clip),
                    delayUs::get
                )
            )
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(delayMs) {
        if (delayUs.getAndSet(delayMs * 1_000L) == delayMs * 1_000L) return@LaunchedEffect
        delay(300)
        player.seekTo(0)
    }
    AndroidView(
        factory = { SurfaceView(it).also(player::setVideoSurfaceView) },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
internal fun SyncTestPanel(delayMs: Int, onStep: (later: Boolean) -> Unit, onSave: () -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    val pressed = remember { booleanArrayOf(false) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(
        modifier
            .arcSurface(SurfaceKind.PLAIN, RoundedCornerShape(28.dp), Color(0xE6121316))
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                val native = event.nativeKeyEvent
                when (native.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (native.action == KeyEvent.ACTION_DOWN) onStep(native.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        // On release, and only of a press that began here: the press that opened this page ends here too.
                        if (native.action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) pressed[0] = true
                        if (native.action == KeyEvent.ACTION_UP && pressed[0]) onSave()
                        true
                    }
                    else -> false
                }
            }
            .focusable()
            .padding(horizontal = 32.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            if (delayMs == 0) stringResource(R.string.sync_test_none)
            else stringResource(if (delayMs > 0) R.string.sync_test_later else R.string.sync_test_earlier, kotlin.math.abs(delayMs)),
            style = MaterialTheme.typography.titleLarge, color = Color.White
        )
        Text(
            stringResource(R.string.sync_test_help),
            style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .75f), textAlign = TextAlign.Center
        )
    }
}
