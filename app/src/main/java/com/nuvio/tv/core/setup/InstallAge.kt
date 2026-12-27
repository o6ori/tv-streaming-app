package com.nuvio.tv.core.setup

import android.content.Context
import android.os.Process
import android.os.SystemClock
import java.io.File

/**
 * Whether the app was used before this start. The package's own dates cannot tell: they stay when the data is cleared,
 * and change with each update.
 */
internal object InstallAge {
    fun usedBefore(context: Context): Boolean {
        val startedAt = System.currentTimeMillis() - (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime())
        return usedBefore(File(context.applicationInfo.dataDir), startedAt)
    }

    /** Settings written before the app was started this time can only come from an earlier start. */
    fun usedBefore(data: File, startedAtMs: Long): Boolean =
        listOf(File(data, "files/datastore"), File(data, "shared_prefs")).any { folder ->
            folder.listFiles().orEmpty().any { it.isFile && it.lastModified() in 1 until startedAtMs - SLACK_MS }
        }

    /** File dates are kept in whole seconds on some boxes. */
    private const val SLACK_MS = 2_000L
}
