package com.nuvio.tv.core.performance

import android.os.Build
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps Android 9 from sweeping the whole memory again and again while the viewer browses.
 *
 * Android 9 starts a full collection for every 4 MB of new pictures, whatever else is going on. That is six posters, so
 * a step to the next row had one or two running through it: each keeps a processor core busy for over half a second and
 * makes everything the screen thread does slower meanwhile. Later versions count pictures against the size of the
 * memory instead.
 *
 * Here a decoded picture is taken off that count, and this counts it instead: the collection comes once the remote rests,
 * or at [MOST_BYTES] at the latest, so pictures no longer shown never pile up. `adb shell setprop debug.arc.collect 0`
 * before a start leaves it out, and another number is the most in MB, for comparing.
 */
object CalmCollection {
    private const val TAG = "CalmCollection"

    /** Less than this is not worth a collection of its own. */
    internal const val LEAST_BYTES = 12L * 1024 * 1024

    /** 48, 16 and 0 MB, two runs each on the stick, showed no clear difference; a small one would collect during steps. */
    internal const val MOST_BYTES = 48L * 1024 * 1024
    internal const val REST_MS = 700L
    private const val LOOK_EVERY_MS = 150L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val waiting = AtomicLong()
    private val looking = AtomicBoolean(false)
    @Volatile private var collections = 0L
    private val mostBytes by lazy { setting()?.toLongOrNull()?.takeIf { it > 0 }?.let { it shl 20 } ?: MOST_BYTES }

    private val takeOff: ((Int) -> Unit)? by lazy {
        if (Build.VERSION.SDK_INT != Build.VERSION_CODES.P || setting() == "0") return@lazy null
        runCatching {
            // Opened for this app by FastLayers; without that this fails and everything stays Android's own way.
            val type = Class.forName("dalvik.system.VMRuntime")
            val runtime = type.getMethod("getRuntime").invoke(null)
            val free: Method = type.getMethod("registerNativeFree", Integer.TYPE)
            free.invoke(runtime, 0)
            val call: (Int) -> Unit = { free.invoke(runtime, it) }
            call
        }.onFailure { Log.w(TAG, "off: ${it.javaClass.simpleName}") }.getOrNull()
    }

    /** A picture of [bytes] was just decoded. [restedMs] is how long the remote has not been touched. */
    fun onPicture(bytes: Long, restedMs: () -> Long) {
        if (bytes <= 0 || bytes > Int.MAX_VALUE) return
        val off = takeOff ?: return
        off(bytes.toInt())
        waiting.addAndGet(bytes)
        if (!looking.compareAndSet(false, true)) return
        scope.launch {
            try {
                while (true) {
                    val now = count()
                    // Android's own collection, for the app's other memory, has let the pictures go too.
                    if (now != collections) { collections = now; waiting.set(0) }
                    val held = waiting.get()
                    if (held < LEAST_BYTES) break
                    if (isDue(held, restedMs(), mostBytes)) {
                        waiting.set(0)
                        val from = SystemClock.elapsedRealtime()
                        Runtime.getRuntime().gc()
                        collections = count()
                        if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "${held shr 20} MB, ${SystemClock.elapsedRealtime() - from} ms")
                        break
                    }
                    delay(LOOK_EVERY_MS)
                }
            } finally {
                looking.set(false)
            }
        }
    }

    internal fun isDue(heldBytes: Long, restedMs: Long, mostBytes: Long = MOST_BYTES): Boolean =
        heldBytes >= mostBytes || (heldBytes >= LEAST_BYTES && restedMs >= REST_MS)

    private fun count(): Long = Debug.getRuntimeStat("art.gc.gc-count")?.toLongOrNull() ?: 0L

    private fun setting(): String? = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            .invoke(null, "debug.arc.collect") as? String
    }.getOrNull()
}
