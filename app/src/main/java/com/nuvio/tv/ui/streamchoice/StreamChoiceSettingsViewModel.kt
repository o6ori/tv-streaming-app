package com.nuvio.tv.ui.streamchoice

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.formatcheck.FormatCheckStore
import com.nuvio.tv.core.streamrules.DeviceFacts
import com.nuvio.tv.core.streamrules.DeviceFactsSource
import com.nuvio.tv.core.streamrules.LiveDeviceProbe
import com.nuvio.tv.core.streamrules.SoundSystem
import com.nuvio.tv.core.streamrules.ViewingStyle
import com.nuvio.tv.data.local.StreamChoiceSettings
import com.nuvio.tv.data.local.StreamChoiceSettingsDataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StreamChoiceSettingsViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val store: StreamChoiceSettingsDataStore,
    private val deviceFacts: DeviceFactsSource
) : ViewModel() {
    val settings: StateFlow<StreamChoiceSettings> = store.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StreamChoiceSettings())

    val facts: StateFlow<DeviceFacts?> = deviceFacts.facts

    val probe: StateFlow<LiveDeviceProbe?> = deviceFacts.probe

    /** When the Format check last ran on this box, or null. */
    val formatCheckAtMs: StateFlow<Long?> = FormatCheckStore.results(context).map { it?.atMs }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        deviceFacts.refresh()
    }

    fun setStyle(style: ViewingStyle) = viewModelScope.launch { store.setStyle(style) }

    fun setSound(sound: SoundSystem) = viewModelScope.launch { store.setSound(sound) }

    fun setListExtras(on: Boolean) = viewModelScope.launch { store.setListExtras(on) }

    fun setStayWithinSpeed(on: Boolean) = viewModelScope.launch { store.setStayWithinSpeed(on) }
}
