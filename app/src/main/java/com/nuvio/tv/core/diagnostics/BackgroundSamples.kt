package com.nuvio.tv.core.diagnostics

import android.content.Context
import android.os.Looper
import java.io.File
import kotlin.concurrent.thread

/**
 * For finding what else keeps a box busy while pictures are drawn: with `adb shell setprop debug.arc.others 1` before a
 * start, what every thread but the screen's is running is counted for a minute and a half, to `files/others.txt` in
 * the app's own folder on the shared storage. Off, it is one look at a setting. Read the names with mapping.txt.
 */
object BackgroundSamples {
    private const val EVERY_MS = 25L
    private const val DEPTH = 60
    private const val LONGEST_MS = 90_000L

    /** Calls a thread sits in while it waits; Android reports those as running. */
    private val WAITS = setOf(
        "nativePollOnce", "park", "parkNanos", "wait", "sleep", "epollWait", "poll", "poll0", "accept", "read0",
        "recvfromBytes", "nativeWaitForEvents", "SSL_read", "ENGINE_SSL_read_direct", "nativeRead", "android_getaddrinfo"
    )

    fun startIfAsked(context: Context) {
        val asked = runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
                .invoke(null, "debug.arc.others") as? String
        }.getOrNull() == "1"
        if (!asked) return
        val folder = context.getExternalFilesDir(null) ?: return
        val screen = Looper.getMainLooper().thread
        thread(name = "BackgroundSamples", isDaemon = true) {
            runCatching {
                File(folder, "others.txt").bufferedWriter().use { out ->
                    val me = Thread.currentThread()
                    val until = System.nanoTime() + LONGEST_MS * 1_000_000
                    while (System.nanoTime() < until) {
                        val at = System.nanoTime()
                        val all = arrayOfNulls<Thread>(Thread.activeCount() + 16)
                        val count = Thread.enumerate(all)
                        for (i in 0 until count) {
                            val one = all[i] ?: continue
                            if (one === screen || one === me || one.state != Thread.State.RUNNABLE) continue
                            val stack = one.stackTrace
                            if (stack.isEmpty() || stack[0].methodName in WAITS) continue
                            out.append("@").append(at.toString()).append(' ').append(one.name).append('\n')
                            stack.take(DEPTH).forEach { frame ->
                                out.append(frame.className).append('.').append(frame.methodName).append(':')
                                    .append(frame.lineNumber.toString()).append('\n')
                            }
                        }
                        Thread.sleep(EVERY_MS)
                    }
                }
            }
        }
    }
}
