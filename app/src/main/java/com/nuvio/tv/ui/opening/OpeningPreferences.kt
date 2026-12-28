package com.nuvio.tv.ui.opening

import android.content.Context
import android.content.SharedPreferences

/** Whether the start plays, and with sound. Kept apart from the profiles: it is read before any of them is known. */
class OpeningPreferences(context: Context) {
    private val stored: SharedPreferences = context.applicationContext.getSharedPreferences("opening", Context.MODE_PRIVATE)

    var animation: Boolean
        get() = stored.getBoolean("animation", true)
        set(value) = stored.edit().putBoolean("animation", value).apply()

    var sound: Boolean
        get() = stored.getBoolean("sound", true)
        set(value) = stored.edit().putBoolean("sound", value).apply()
}
