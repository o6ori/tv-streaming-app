package com.nuvio.tv.ui.components

import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Lays the words of a new page's texts out beside the screen thread, in the time between the page naming them and
 * needing their size. Android remembers each word's shape, so the screen thread then only puts them in place.
 */
internal object TextAhead {
    /** `adb shell setprop debug.arc.textahead 0` leaves it all to the screen thread, for comparing on a box; read once. */
    val executor: Executor? by lazy {
        of(runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.arc.textahead") as? String
        }.getOrNull())
    }

    fun of(choice: String?): Executor? =
        if (choice == "0") null else Executors.newSingleThreadExecutor { work -> Thread(work, "text-ahead").apply { isDaemon = true } }
}
