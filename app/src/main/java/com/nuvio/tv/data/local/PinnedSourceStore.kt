package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.streamrules.SourcePin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** The source pinned to a title, per profile, kept by the title's own id so a show's next episode uses it too. */
@Singleton
class PinnedSourceStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    val pins: StateFlow<Map<String, SourcePin>> = profileManager.activeProfileId
        .flatMapLatest { factory.get(it, FEATURE).data }
        .map { prefs -> prefs.asMap().mapNotNull { (key, value) -> decode(value as? String)?.let { key.name to it } }.toMap() }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    suspend fun pin(titleId: String, pin: SourcePin) {
        store().edit { it[stringPreferencesKey(titleId)] = encode(pin) }
    }

    suspend fun unpin(titleId: String) {
        store().edit { it.remove(stringPreferencesKey(titleId)) }
    }

    private fun store() = factory.get(profileManager.activeProfileId.value, FEATURE)

    companion object {
        private const val FEATURE = "pinned_sources"

        internal fun encode(pin: SourcePin): String =
            JSONObject().put("addon", pin.addon).putOpt("group", pin.group).putOpt("resolution", pin.resolution).toString()

        internal fun decode(text: String?): SourcePin? = runCatching {
            val json = JSONObject(text.orEmpty())
            SourcePin(
                group = json.optString("group").takeIf { it.isNotBlank() },
                addon = json.getString("addon"),
                resolution = if (json.has("resolution")) json.getInt("resolution") else null
            )
        }.getOrNull()
    }
}
