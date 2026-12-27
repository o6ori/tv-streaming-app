package com.nuvio.tv.core.player

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.tv.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Whether a small copy may be taken of a trailer that plays on a video plane. On some boxes such a copy crashes inside
 * the graphics driver, where the app can't catch it. So a note is on disk while copies are taken, and a box on which the
 * app went away twice in a row with the note still there takes no more until the app is updated. Twice, because the
 * viewer or the system can also end the app at that moment.
 */
internal object PlaneCopyGuard {
    private const val PREFERENCES = "trailer_plane_copy"
    private const val KEY_LEFT = "left"
    private const val KEY_VERSION = "version"
    private const val STRIKES = 2
    @Volatile private var allowed = false

    fun mayCopy(left: Int, leftBy: Int, version: Int): Boolean = leftBy != version || left < STRIKES

    /** Only between [begin] and [end]. */
    fun allowed(): Boolean = allowed

    /** Counts the copying about to start as left unfinished until [end] says otherwise. */
    suspend fun begin(context: Context) = withContext(Dispatchers.IO) {
        val prefs = prefs(context)
        val version = BuildConfig.VERSION_CODE
        val leftBy = prefs.getInt(KEY_VERSION, 0)
        val left = if (leftBy == version) prefs.getInt(KEY_LEFT, 0) else 0
        allowed = mayCopy(left, leftBy, version) &&
            prefs.edit().putInt(KEY_LEFT, left + 1).putInt(KEY_VERSION, version).commit()
    }

    /** Leaving the note of a box that takes no copies alone. */
    suspend fun end(context: Context) = withContext(NonCancellable + Dispatchers.IO) {
        if (allowed) {
            allowed = false
            prefs(context).edit().putInt(KEY_LEFT, 0).commit()
        }
        Unit
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
