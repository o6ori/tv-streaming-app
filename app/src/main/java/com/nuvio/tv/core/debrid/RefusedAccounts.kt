package com.nuvio.tv.core.debrid

import android.content.Context
import android.widget.Toast
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.ArcNotice
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debrid accounts that were turned away since the app started, so their sources are passed over and the viewer is told
 * once. A new key, or a source that plays after all, clears the mark.
 */
@Singleton
class RefusedAccounts(private val tell: (providerId: String) -> Unit) {
    @Inject
    constructor(@ApplicationContext context: Context) : this({ providerId ->
        val text = context.getString(R.string.debrid_account_refused, DebridProviders.displayName(providerId))
        ArcNotice.makeText(context, text, Toast.LENGTH_LONG).show()
    })

    private val keys = MutableStateFlow<Map<String, String>>(emptyMap())
    private val told = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    val current: StateFlow<Map<String, String>> = keys.asStateFlow()

    fun isRefused(providerId: String, key: String): Boolean = keys.value[providerId]?.let { it == key.trim() } == true

    fun refused(providerId: String, key: String, tell: Boolean) {
        keys.update { it + (providerId to key.trim()) }
        if (tell && told.add("$providerId|${key.trim().hashCode()}")) this.tell(providerId)
    }

    fun accepted(providerId: String) {
        keys.update { it - providerId }
    }
}
