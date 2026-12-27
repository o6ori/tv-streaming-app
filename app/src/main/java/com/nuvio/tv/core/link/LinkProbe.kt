package com.nuvio.tv.core.link

import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request

/** Finds out whether a link without a telling ending leads to a video. Links of debrid services often have none. */
class LinkProbe @Inject constructor(client: OkHttpClient) {
    private val client by lazy { client.newBuilder().callTimeout(8, TimeUnit.SECONDS).build() }

    suspend fun isVideo(url: String): Boolean = runInterruptible(Dispatchers.IO) {
        runCatching {
            // One byte is enough, and unlike HEAD every server answers it.
            val request = Request.Builder().url(url).header("Range", "bytes=0-0").build()
            client.newCall(request).execute().use { it.isSuccessful && isVideoType(it.header("Content-Type")) }
        }.getOrDefault(false)
    }

    companion object {
        fun isVideoType(contentType: String?): Boolean {
            val type = contentType.orEmpty().substringBefore(';').trim().lowercase()
            return type.startsWith("video/") || "mpegurl" in type || type == "application/dash+xml" ||
                type == "application/octet-stream" || type == "application/x-matroska"
        }
    }
}
