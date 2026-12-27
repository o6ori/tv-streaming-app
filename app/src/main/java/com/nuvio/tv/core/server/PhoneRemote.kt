package com.nuvio.tv.core.server

import android.app.Instrumentation
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.internal.GeneratedComponentManager
import dagger.hilt.internal.GeneratedComponentManagerHolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.SecureRandom
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/** What is open on the TV and can take a command. Set on the screen's thread, and called on it. */
interface RemoteTarget {
    /** False while the TV must not leave what it shows, such as the profile picker or a film. */
    fun maySearch(): Boolean
    fun search(words: String)
    fun open(title: RemoteTitle)
    fun touched()
}

interface RemotePlayer {
    fun playPause()
    fun seekBy(seconds: Int)
}

/**
 * The phone as a remote. The server listens only while its code is on the TV or a phone is paired, and only while the
 * app is in front. A pairing ends after 12 hours or with [disconnect].
 */
@Singleton
class PhoneRemote internal constructor(
    private val page: (String) -> String,
    private val now: () -> Long,
    private val press: (RemoteKey) -> Unit,
    private val onScreen: (() -> Unit) -> Unit,
    private val listen: (String, () -> String, RemoteActions, Int?) -> RemoteServer?
) : RemoteActions {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        page = { token -> RemoteWebPage.html(context, token) },
        now = System::currentTimeMillis,
        press = AppKeys::press,
        onScreen = Handler(Looper.getMainLooper()).let { handler -> { work -> handler.post(work) } },
        listen = { token, page, actions, port -> RemoteServer.start(token, page, actions, port) }
    )

    private var server: RemoteServer? = null
    private var token = ""
    private var port: Int? = null
    private var pairedAt = 0L
    private var codeShown = false
    private var appInFront = false
    private val pairedState = MutableStateFlow(false)

    /** Whether a phone has used the code. */
    val paired: StateFlow<Boolean> = pairedState.asStateFlow()

    @Volatile var target: RemoteTarget? = null
    @Volatile var player: RemotePlayer? = null
    @Volatile var shown: List<RemoteTitle> = emptyList()

    /** Words from the phone for the search page to take; null once it has. */
    val words = MutableStateFlow<String?>(null)

    /** Starts listening for the code on the screen and gives what the code holds, or null when nothing can listen. */
    @Synchronized
    fun showCode(): String? {
        codeShown = true
        appInFront = true
        if (over()) end()
        return resume()?.path
    }

    @Synchronized
    fun hideCode() {
        codeShown = false
        if (!pairedState.value) end()
    }

    @Synchronized
    fun disconnect() {
        end()
        if (codeShown) resume()
    }

    /** What the code holds now; another one after [disconnect]. */
    @Synchronized
    fun path(): String? = server?.path

    @Synchronized
    fun appShown() {
        appInFront = true
        if (over()) end() else if (pairedState.value || codeShown) resume()
    }

    @Synchronized
    fun appHidden() {
        appInFront = false
        server?.stop()
        server = null
    }

    private fun resume(): RemoteServer? {
        server?.let { return it }
        if (!appInFront) return null
        if (token.isEmpty()) token = ByteArray(5).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        val current = token
        return listen(current, { page(current) }, this, port)?.also {
            server = it
            port = it.listeningPort
        }
    }

    private fun end() {
        server?.stop()
        server = null
        token = ""
        pairedAt = 0
        pairedState.value = false
    }

    private fun over(): Boolean = pairedState.value && now() - pairedAt !in 0 until PAIRED_FOR_MS

    @Synchronized
    override fun heardFrom(): Boolean {
        if (over()) {
            // Not from inside its own request: that would wait for itself.
            onScreen { synchronized(this) { if (over()) end() } }
            return false
        }
        if (!pairedState.value) {
            pairedAt = now()
            pairedState.value = true
        }
        return true
    }

    override fun titles(): List<RemoteTitle> = shown

    override fun run(command: RemoteCommand): Boolean {
        val target = target ?: return false
        return when (command) {
            is RemoteCommand.Key -> true.also { press(command.key) }
            RemoteCommand.PlayPause -> onPlayer { playPause() }
            is RemoteCommand.Seek -> onPlayer { seekBy(command.seconds) }
            is RemoteCommand.Text -> target.maySearch().also { may ->
                if (may) onScreen {
                    target.touched()
                    target.search(command.value)
                }
            }
            is RemoteCommand.OpenTitle -> {
                // Only what search shows: it already leaves out what this profile may not see.
                val title = shown.firstOrNull { it.id == command.id && it.type == command.type }
                if (title == null || !target.maySearch()) return false
                onScreen {
                    target.touched()
                    target.open(title)
                }
                true
            }
        }
    }

    private fun onPlayer(act: RemotePlayer.() -> Unit): Boolean {
        val player = player ?: return false
        onScreen {
            target?.touched()
            player.act()
        }
        return true
    }

    companion object {
        const val PAIRED_FOR_MS = 12 * 60 * 60 * 1_000L
        const val MAX_TITLES = 30
    }
}

/** Presses a key as the TV's own remote does, whatever window of this app is in front, pop-ups too. */
private object AppKeys {
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "phone-remote").apply { isDaemon = true } }
    private val instrumentation by lazy { Instrumentation() }

    fun press(key: RemoteKey) {
        val code = when (key) {
            RemoteKey.UP -> KeyEvent.KEYCODE_DPAD_UP
            RemoteKey.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
            RemoteKey.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
            RemoteKey.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
            RemoteKey.OK -> KeyEvent.KEYCODE_DPAD_CENTER
            RemoteKey.BACK -> KeyEvent.KEYCODE_BACK
        }
        // Android refuses it when another app's window is in front, and then the press is not for this app.
        thread.execute { runCatching { instrumentation.sendKeyDownUpSync(code) } }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface PhoneRemoteEntryPoint {
    fun phoneRemote(): PhoneRemote
}

/** Null only outside the app itself, in plain unit tests and previews. */
@Composable
fun rememberPhoneRemote(): PhoneRemote? {
    val app = LocalContext.current.applicationContext
    return remember {
        if (app !is GeneratedComponentManager<*> && app !is GeneratedComponentManagerHolder) null
        else EntryPointAccessors.fromApplication(app, PhoneRemoteEntryPoint::class.java).phoneRemote()
    }
}
