package com.nuvio.tv.core.tmdb

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.secret.SecretBox
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** The key TMDB is asked with: the one typed on this box, else the one the app was built with. Sealed on disk. */
object TmdbKey {
    private const val PREFERENCES = "tmdb_key"
    private const val KEY = "own"
    private val V3 = Regex("[0-9a-f]{32}")

    @Volatile private var app: Context? = null
    private val saved = MutableStateFlow(0)
    @Volatile private var opened: String? = null

    /** Nothing is read yet; the first one to ask does. */
    fun init(context: Context) {
        app = context.applicationContext ?: context
        opened = null
    }

    /** The key typed on this box, or empty. */
    val own: String
        get() = opened ?: synchronized(this) {
            opened ?: SecretBox.device.open(preferences()?.getString(KEY, null)).also { if (app != null) opened = it }
        }

    val value: String get() = own.ifBlank { BuildConfig.TMDB_API_KEY }

    /** [value] now and after each change. */
    val values: Flow<String> = saved.map { value }

    fun save(typed: String) {
        synchronized(this) {
            preferences()?.edit()?.putString(KEY, SecretBox.device.seal(clean(typed)))?.apply()
            opened = clean(typed)
        }
        saved.value++
    }

    /** The key has no spaces and no capitals of its own; phones and copying add both. */
    fun clean(typed: String): String = typed.filterNot(Char::isWhitespace).lowercase()

    /** TMDB shows two: the short API key, which works here, and a long read access token, which does not. */
    fun looksRight(typed: String): Boolean = V3.matches(clean(typed))

    private fun preferences(): SharedPreferences? = app?.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
