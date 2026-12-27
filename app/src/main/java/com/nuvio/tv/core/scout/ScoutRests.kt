package com.nuvio.tv.core.scout

import android.content.Context
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The titles each profile answered on the one-at-a-time page, and when, so they stay away for a while. */
@Singleton
class ScoutRests internal constructor(private val folder: () -> File) {
    @Inject
    constructor(@ApplicationContext context: Context) : this({ File(context.filesDir, "scout") })

    private val adapter = Moshi.Builder().build()
        .adapter<Map<String, Long>>(Types.newParameterizedType(Map::class.java, String::class.java, Long::class.javaObjectType))
    private val writing = Mutex()

    private fun file(profileId: Int) = File(folder(), "rests_$profileId.json")

    private fun read(profileId: Int): Map<String, Long> =
        runCatching { adapter.fromJson(file(profileId).readText()) }.getOrNull().orEmpty()

    suspend fun of(profileId: Int): Map<String, Long> = writing.withLock { withContext(Dispatchers.IO) { read(profileId) } }

    /** [since] null takes the rest away. Rests that are over are dropped on the way. */
    suspend fun set(profileId: Int, key: String, since: Long?, now: Long = System.currentTimeMillis()) = writing.withLock {
        withContext(Dispatchers.IO) {
            val kept = read(profileId).filterValues { now - it < DISCOVER_REST_MS } - key
            val file = file(profileId)
            file.parentFile?.mkdirs()
            file.writeText(adapter.toJson(if (since == null) kept else kept + (key to since)))
        }
    }
}
