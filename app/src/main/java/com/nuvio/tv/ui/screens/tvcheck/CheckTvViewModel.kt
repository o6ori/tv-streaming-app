package com.nuvio.tv.ui.screens.tvcheck

import android.app.Activity
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.assessment.AssessmentInputs
import com.nuvio.tv.core.assessment.DeviceAssessmentEngine
import com.nuvio.tv.core.formatcheck.FormatCheckEnd
import com.nuvio.tv.core.formatcheck.FormatCheckMode
import com.nuvio.tv.core.formatcheck.FormatCheckSession
import com.nuvio.tv.core.formatcheck.FormatCheckStore
import com.nuvio.tv.core.network.GeneralNetworkSpeedTest
import com.nuvio.tv.core.streamrules.DeviceFactsSource
import com.nuvio.tv.core.tvcheck.TunePlan
import com.nuvio.tv.core.tvcheck.TvCheckApplier
import com.nuvio.tv.core.tvcheck.TvCheckParts
import com.nuvio.tv.core.tvcheck.TvCheckRunner
import com.nuvio.tv.core.tvcheck.TvCheckState
import com.nuvio.tv.core.tvcheck.TvSuggestion
import com.nuvio.tv.core.tvcheck.TvSuggestions
import com.nuvio.tv.data.local.PlayerSettingsDataStore
import com.nuvio.tv.data.local.StreamChoiceSettingsDataStore
import com.nuvio.tv.ui.screens.player.AudioOutputRouteDetector
import com.nuvio.tv.ui.streamchoice.TvFactsText
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference
import javax.inject.Inject

enum class ApplyOutcome { APPLIED, UNDONE, SETTINGS_CHANGED }

@HiltViewModel
class CheckTvViewModel @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val deviceFacts: DeviceFactsSource,
    private val streamChoice: StreamChoiceSettingsDataStore,
    private val player: PlayerSettingsDataStore,
    private val applier: TvCheckApplier
) : ViewModel() {
    private var activity = WeakReference<Activity>(null)
    private var job: Job? = null

    private val parts = object : TvCheckParts {
        override suspend fun formats(): FormatCheckEnd = coroutineScope {
            val end = async(start = CoroutineStart.UNDISPATCHED) { FormatCheckSession.ends.first() }
            FormatCheckSession.requestStart(FormatCheckMode.QUICK)
            // The request is dropped when another page of the app is in front, and then no end ever comes.
            val began = withTimeoutOrNull(START_WAIT_MS) {
                while (!FormatCheckSession.active && !end.isCompleted) kotlinx.coroutines.delay(50)
            } != null
            if (began) end.await() else FormatCheckEnd.FAILED.also { end.cancel() }
        }

        override suspend fun speed(): Boolean {
            deviceFacts.refresh()
            val result = runCatching { GeneralNetworkSpeedTest.run(onLatency = {}, onDownloading = {}) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
            val mbps = result?.takeIf { it.failure == null }?.mbps?.takeIf { it > 0.0 } ?: return false
            deviceFacts.saveSpeed(mbps, steady = result.failedWorkers == 0)
            // The suggestion reads the facts, which follow the save a moment later.
            withTimeoutOrNull(FACTS_WAIT_MS) { deviceFacts.facts.first { it?.speedMbps == mbps } }
            return true
        }

        override suspend fun hasLastPlayed(): Boolean = !player.lastPlaybackDiagnostics.first().streamUrl.isNullOrBlank()

        override suspend fun tune(): TunePlan? {
            val profileId = player.activeProfileId
            val (settings, lastPlayed) = player.assessmentInputValuesForProfile(profileId).first()
            val result = DeviceAssessmentEngine.run(
                context = context,
                activity = activity.get(),
                settings = settings,
                diagnostics = lastPlayed,
                onSweepState = {},
                onSweepPassAdded = {},
                onSweepPassResult = { _, _, _ -> }
            )
            return TunePlan.from(result, profileId, AssessmentInputs.capture(settings, lastPlayed))
        }

        override suspend fun suggestions(tune: TunePlan?): List<TvSuggestion> = TvSuggestions.from(
            suggestedStyle = deviceFacts.facts.value?.let { TvFactsText.suggest(it).style },
            currentStyle = streamChoice.settings.first().style,
            formats = FormatCheckStore.results(context).first(),
            currentRouteKey = AudioOutputRouteDetector.detect(context)?.key,
            tune = tune
        )
    }

    private val runner = TvCheckRunner(parts)
    internal val state: StateFlow<TvCheckState> = runner.state
    val facts = deviceFacts.facts
    val probe = deviceFacts.probe
    val canUndo: StateFlow<Boolean> = applier.canUndo.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _outcome = MutableStateFlow<ApplyOutcome?>(null)
    val outcome: StateFlow<ApplyOutcome?> = _outcome.asStateFlow()

    init {
        deviceFacts.refresh()
    }

    fun start(from: Activity?) {
        if (job?.isActive == true) return
        activity = WeakReference(from)
        _outcome.value = null
        job = viewModelScope.launch { runner.run() }
    }

    fun stop() {
        job?.cancel()
        runner.stopped()
    }

    internal fun apply(chosen: List<TvSuggestion>) {
        viewModelScope.launch {
            _outcome.value = if (applier.apply(chosen)) ApplyOutcome.APPLIED else ApplyOutcome.SETTINGS_CHANGED
        }
    }

    fun undo() {
        viewModelScope.launch { if (applier.undo()) _outcome.value = ApplyOutcome.UNDONE }
    }

    private companion object {
        const val START_WAIT_MS = 5_000L
        const val FACTS_WAIT_MS = 2_000L
    }
}
