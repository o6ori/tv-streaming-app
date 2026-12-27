package com.nuvio.tv.ui.screens.setup

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.debrid.DebridProviders
import com.nuvio.tv.core.setup.FirstRunFacts
import com.nuvio.tv.core.setup.FirstRunState
import com.nuvio.tv.core.setup.FirstRunStatus
import com.nuvio.tv.core.setup.FirstRunStep
import com.nuvio.tv.core.setup.InstallAge
import com.nuvio.tv.data.local.AppOnboardingDataStore
import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.enabledAddons
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** An addon that lists films is not enough: something has to offer streams. */
internal fun List<Addon>.canPlay(): Boolean =
    enabledAddons().any { addon -> addon.resources.any { it.name.equals("stream", ignoreCase = true) } }

@HiltViewModel
class FirstRunViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val onboarding: AppOnboardingDataStore,
    private val debrid: DebridSettingsDataStore,
    private val addons: AddonRepository,
    private val progress: WatchProgressRepository
) : ViewModel() {
    /** Null while unknown, and for good once the first run is over: nothing else is then read. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<FirstRunState?> = onboarding.firstRun.map { it?.status }.distinctUntilChanged()
        .flatMapLatest { status ->
            if (status == null || status == FirstRunStatus.OVER) flowOf(null)
            else combine(onboarding.firstRun, facts()) { kept, facts -> kept?.let { FirstRunState(it, facts) } }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            if (onboarding.firstRun.first() == null) onboarding.beginFirstRun(newInstall = !InstallAge.usedBefore(context))
        }
    }

    private fun facts(): Flow<FirstRunFacts> = combine(
        debrid.settings.map { DebridProviders.configuredServices(it).isNotEmpty() },
        addons.getInstalledAddons().map { it.canPlay() },
        progress.allProgress.map { it.isNotEmpty() },
        ::FirstRunFacts
    ).distinctUntilChanged()

    fun done(step: FirstRunStep) = mark(step, skipped = false)

    fun skip(step: FirstRunStep) = mark(step, skipped = true)

    /** From the bar on Home: what was skipped is offered again, and then [open]. */
    fun comeBack(open: () -> Unit) {
        viewModelScope.launch {
            onboarding.offerSkippedAgain()
            open()
        }
    }

    private fun mark(step: FirstRunStep, skipped: Boolean) {
        viewModelScope.launch { onboarding.markFirstRun(step, skipped) }
    }

    /** Home is next. The list waits there while nothing can be played, and is over once something can. */
    fun leave() {
        viewModelScope.launch {
            onboarding.setFirstRunStatus(if (state.value?.facts?.addon == true) FirstRunStatus.OVER else FirstRunStatus.LATER)
        }
    }
}
