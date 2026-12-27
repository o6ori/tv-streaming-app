package com.nuvio.tv.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nuvio.tv.core.setup.FirstRunProgress
import com.nuvio.tv.core.setup.FirstRunStatus
import com.nuvio.tv.core.setup.FirstRunStep
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appOnboardingDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "app_onboarding",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

internal fun Context.backupOnboardingStore(): DataStore<Preferences> = appOnboardingDataStore

@Singleton
class AppOnboardingDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val dataStore = context.appOnboardingDataStore
    private val hasSeenAuthQrOnFirstLaunchKey = booleanPreferencesKey("has_seen_auth_qr_on_first_launch")

    val hasSeenAuthQrOnFirstLaunch: Flow<Boolean> = dataStore.data.map { prefs ->
        !com.nuvio.tv.core.build.AppScope.CLOUD_ACCOUNT || (prefs[hasSeenAuthQrOnFirstLaunchKey] ?: false)
    }

    suspend fun setHasSeenAuthQrOnFirstLaunch(value: Boolean) {
        dataStore.edit { prefs ->
            prefs[hasSeenAuthQrOnFirstLaunchKey] = value
        }
    }

    private val firstRunStatusKey = stringPreferencesKey("first_run_status")
    private val firstRunDoneKey = stringSetPreferencesKey("first_run_done")
    private val firstRunSkippedKey = stringSetPreferencesKey("first_run_skipped")

    /** Null until [beginFirstRun] has decided whether this box needs one. */
    val firstRun: Flow<FirstRunProgress?> = dataStore.data.map { prefs ->
        val status = FirstRunStatus.entries.firstOrNull { it.name == prefs[firstRunStatusKey] } ?: return@map null
        FirstRunProgress(status, prefs[firstRunDoneKey].steps(), prefs[firstRunSkippedKey].steps())
    }

    /** Decides once, and for good: a box that was already in use never sees the first run. */
    suspend fun beginFirstRun(newInstall: Boolean) = setFirstRunStatus(
        if (newInstall) FirstRunStatus.RUNNING else FirstRunStatus.OVER, onlyIfNew = true
    )

    suspend fun setFirstRunStatus(status: FirstRunStatus, onlyIfNew: Boolean = false) {
        dataStore.edit { prefs ->
            if (!onlyIfNew || prefs[firstRunStatusKey] == null) prefs[firstRunStatusKey] = status.name
        }
    }

    suspend fun markFirstRun(step: FirstRunStep, skipped: Boolean) {
        dataStore.edit { prefs ->
            val key = if (skipped) firstRunSkippedKey else firstRunDoneKey
            prefs[key] = prefs[key].orEmpty() + step.name
        }
    }

    /** Whoever comes back to the list wants the steps that were passed over; the phone is only another way to do them. */
    suspend fun offerSkippedAgain() {
        dataStore.edit { prefs ->
            prefs[firstRunSkippedKey] = prefs[firstRunSkippedKey].orEmpty().intersect(setOf(FirstRunStep.PHONE.name))
        }
    }

    private fun Set<String>?.steps(): Set<FirstRunStep> =
        orEmpty().mapNotNull { name -> FirstRunStep.entries.firstOrNull { it.name == name } }.toSet()
}
