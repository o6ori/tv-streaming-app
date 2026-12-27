package com.nuvio.tv.core.privacy

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.core.profile.ProfileManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import dagger.hilt.internal.GeneratedComponentManager
import dagger.hilt.internal.GeneratedComponentManagerHolder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * While it is on, watching leaves nothing behind: no place to resume, no watched mark, no search, no link, nothing for
 * a tracker. It is each profile's own and stays on until it is turned off, also over a restart. What the viewer does by
 * hand, such as marking a title as watched, still counts.
 *
 * Read from a small file at once, not later from a flow: a film may start before a flow has its first answer.
 */
@Singleton
class PrivateViewing internal constructor(
    context: Context,
    private val profiles: ProfileManager,
    scope: CoroutineScope
) {
    @Inject
    constructor(@ApplicationContext context: Context, profiles: ProfileManager) :
        this(context, profiles, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    private val file by lazy { context.getSharedPreferences("private_viewing", Context.MODE_PRIVATE) }
    private val privately = MutableStateFlow(file.getStringSet(KEY, null).orEmpty().toSet())

    /** For the screen to show. To decide whether something is kept, ask [now]. */
    val on: StateFlow<Boolean> = combine(privately, profiles.activeProfileId) { ids, active -> active.toString() in ids }
        .stateIn(scope, SharingStarted.Eagerly, now)

    val now: Boolean get() = profiles.activeProfileId.value.toString() in privately.value

    fun set(on: Boolean) {
        val id = profiles.activeProfileId.value.toString()
        privately.update { if (on) it + id else it - id }
        file.edit().putStringSet(KEY, privately.value).apply()
    }

    private companion object {
        const val KEY = "profiles"
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface PrivateViewingEntryPoint {
    fun privateViewing(): PrivateViewing
}

/** Null only outside the app itself, in plain unit tests and previews. */
@Composable
fun rememberPrivateViewing(): PrivateViewing? {
    val app = LocalContext.current.applicationContext
    return remember {
        if (app !is GeneratedComponentManager<*> && app !is GeneratedComponentManagerHolder) null
        else EntryPointAccessors.fromApplication(app, PrivateViewingEntryPoint::class.java).privateViewing()
    }
}

@Composable
fun PrivateViewing?.isOn(): State<Boolean> = remember(this) { this?.on ?: MutableStateFlow(false) }.collectAsState()
