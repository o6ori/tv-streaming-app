package com.nuvio.tv.ui.screens.kidslock

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.ratinglimit.KidsLock
import com.nuvio.tv.core.sync.ProfileSyncService
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.screens.profile.ProfilePinOverlay
import com.nuvio.tv.ui.screens.profile.ProfilePinOverlayState
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class KidsLockUiState(
    /** Null until it is known; every profile that is not a kids one is open from the first frame. */
    val open: Boolean? = null,
    val owner: UserProfile? = null,
    val checking: Boolean = false,
    val problem: String? = null
)

@HiltViewModel
class KidsLockViewModel @Inject constructor(
    private val lock: KidsLock,
    private val pins: ProfileSyncService,
    @param:ApplicationContext private val context: Context
) : ViewModel() {
    private val _state = MutableStateFlow(KidsLockUiState(open = if (lock.isKids()) null else true))
    val state: StateFlow<KidsLockUiState> = _state.asStateFlow()

    private var asking: Job? = null
    private var inside = false

    /** Each time the page comes up, also from a kept one or after sleep: this model outlives the visit it was opened for. */
    fun shown() {
        if (!lock.isKids()) {
            _state.value = KidsLockUiState(open = true)
            return
        }
        asking = viewModelScope.launch {
            val owner = withContext(Dispatchers.IO) { lock.owner() }
            if (owner == null) enter()
            _state.value = KidsLockUiState(open = owner == null, owner = owner)
        }
    }

    fun hidden() {
        asking?.cancel()
        if (inside) lock.left()
        inside = false
        if (lock.isKids()) _state.value = KidsLockUiState()
    }

    private fun enter() {
        if (!inside) lock.entered()
        inside = true
    }

    fun submit(pin: String) {
        val owner = _state.value.owner ?: return
        if (_state.value.checking) return
        _state.update { it.copy(checking = true) }
        asking = viewModelScope.launch {
            val answer = pins.verifyProfilePin(owner.id, pin).getOrNull()
            if (answer?.unlocked == true) {
                lock.open()
                enter()
            }
            _state.update {
                it.copy(
                    open = answer?.unlocked == true,
                    checking = false,
                    problem = when {
                        answer == null -> context.getString(R.string.profile_pin_verify_error)
                        answer.unlocked -> null
                        answer.retryAfterSeconds > 0 -> context.getString(R.string.profile_pin_locked, answer.retryAfterSeconds)
                        else -> context.getString(R.string.profile_pin_incorrect)
                    }
                )
            }
        }
    }

    fun clearProblem() = _state.update { it.copy(problem = null) }
}

/** [content], which on a kids profile the main profile's PIN opens first. */
@Composable
fun KidsLocked(onBack: () -> Unit, viewModel: KidsLockViewModel = hiltViewModel(), content: @Composable () -> Unit) {
    val state by viewModel.state.collectAsState()
    LifecycleStartEffect(viewModel) {
        viewModel.shown()
        onStopOrDispose { viewModel.hidden() }
    }
    when (state.open) {
        true -> content()
        false -> Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background)) {
            val owner = state.owner ?: return@Box
            ProfilePinOverlay(
                state = ProfilePinOverlayState.Ask(
                    profile = owner,
                    heading = stringResource(R.string.kids_lock_heading, owner.name),
                    support = stringResource(R.string.kids_lock_support)
                ),
                isWorking = state.checking,
                errorMessage = state.problem,
                onClearError = viewModel::clearProblem,
                onDismiss = onBack,
                onSubmit = viewModel::submit
            )
        }
        null -> Box(Modifier.fillMaxSize().background(NuvioTheme.colors.Background))
    }
}

/** A kids profile that can see nothing because no key is there to look up ratings with. */
@Composable
fun kidsNeedKey(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    val need = androidx.compose.runtime.remember(context) {
        com.nuvio.tv.core.ratinglimit.ratingLimitGateOrNull(context)?.kidsNeedKey ?: kotlinx.coroutines.flow.flowOf(false)
    }
    return need.collectAsState(initial = false).value
}
