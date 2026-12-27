package com.nuvio.tv.ui.screens.player

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource

/**
 * Box testing only: `adb shell setprop debug.arc.break start` makes the first link of this run dead, `middle` makes
 * it die once [AFTER_BYTES] of it were read, wherever the film was started, `short` makes the file end at that place. `middle:3` does it to the first three links.
 * Without the property nothing is wrapped.
 */
@UnstableApi
internal class BreakOnPurpose(private val how: How, private val links: Int) {
    enum class How { START, MIDDLE, SHORT }

    private val broken = LinkedHashSet<String>()

    fun wrap(factory: DataSource.Factory, url: String): DataSource.Factory {
        synchronized(broken) { if (url !in broken && broken.size < links) broken += url else if (url !in broken) return factory }
        val read = java.util.concurrent.atomic.AtomicLong()
        return DataSource.Factory { Broken(factory.createDataSource(), how, read) }
    }

    private class Broken(private val upstream: DataSource, private val how: How, private val readOfLink: java.util.concurrent.atomic.AtomicLong) : DataSource by upstream {
        private var position = 0L
        private var spec: DataSpec? = null

        override fun open(dataSpec: DataSpec): Long {
            position = dataSpec.position
            if (how == How.START || (how == How.MIDDLE && readOfLink.get() >= AFTER_BYTES)) refuse(dataSpec)
            spec = dataSpec
            return upstream.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (how == How.SHORT && position >= AFTER_BYTES) return C.RESULT_END_OF_INPUT
            if (how == How.MIDDLE && readOfLink.get() >= AFTER_BYTES) refuse(spec!!)
            return upstream.read(buffer, offset, length).also {
                if (it > 0) {
                    position += it
                    readOfLink.addAndGet(it.toLong())
                }
            }
        }

        private fun refuse(dataSpec: DataSpec): Nothing =
            throw HttpDataSource.InvalidResponseCodeException(404, "Broken on purpose", null, emptyMap(), dataSpec, ByteArray(0))
    }

    companion object {
        const val AFTER_BYTES = 60L * 1024 * 1024

        /** Read once, at the first film of the run. */
        val current: BreakOnPurpose? by lazy {
            parse(
                runCatching {
                    Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.arc.break") as? String
                }.getOrNull()
            )
        }

        internal fun parse(value: String?): BreakOnPurpose? {
            val parts = value?.trim()?.split(':') ?: return null
            val how = How.entries.firstOrNull { it.name.equals(parts[0], ignoreCase = true) } ?: return null
            return BreakOnPurpose(how, parts.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1)
        }
    }
}
