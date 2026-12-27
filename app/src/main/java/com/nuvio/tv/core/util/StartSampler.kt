package com.nuvio.tv.core.util

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.io.File

/**
 * Where the screen thread's time goes on a box that allows no profiler. Off unless
 * `adb shell setprop debug.arc.samples <seconds>` is set before the start. Writes to
 * `Android/data/<app id>/files/screen-samples.txt`: a table of stacks, outermost call first, as `S<number> <stack>`, then
 * one `<ms since boot> S<number>` line per sample. Moments with nothing to do are left out.
 */
object StartSampler {
    private const val PROPERTY = "debug.arc.samples"
    private const val EVERY_MS = 5L
    private const val MAX_SECONDS = 60L

    fun startIfAsked(context: Context) {
        val seconds = asked()?.coerceAtMost(MAX_SECONDS)?.takeIf { it > 0 } ?: return
        val main = Looper.getMainLooper().thread
        Thread({
            val stacks = LinkedHashMap<String, Int>()
            val samples = StringBuilder()
            val end = SystemClock.elapsedRealtime() + seconds * 1000
            while (SystemClock.elapsedRealtime() < end) {
                val stack = main.stackTrace
                if (!isIdle(stack)) {
                    val number = stacks.getOrPut(collapse(stack)) { stacks.size }
                    samples.append(SystemClock.elapsedRealtime()).append(" S").append(number).append('\n')
                }
                SystemClock.sleep(EVERY_MS)
            }
            runCatching {
                File(context.getExternalFilesDir(null), "screen-samples.txt").bufferedWriter().use { out ->
                    stacks.forEach { (stack, number) -> out.append("S$number $stack\n") }
                    out.append(samples)
                }
                Log.i("NUVIO_STARTUP_TRACE", "screen samples written")
            }
        }, "arc-samples").apply { priority = Thread.MAX_PRIORITY }.start()
    }

    private fun asked(): Long? = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, PROPERTY) as? String
    }.getOrNull()?.trim()?.toLongOrNull()

    internal fun isIdle(stack: Array<StackTraceElement>): Boolean =
        stack.firstOrNull()?.methodName == "nativePollOnce"

    internal fun collapse(stack: Array<StackTraceElement>): String =
        stack.reversed().joinToString(";") { "${it.className}.${it.methodName}:${it.lineNumber}" }
}
