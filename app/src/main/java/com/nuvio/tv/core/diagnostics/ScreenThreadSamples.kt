package com.nuvio.tv.core.diagnostics

import android.content.Context
import android.os.Looper
import java.io.File
import kotlin.concurrent.thread

/**
 * For finding what makes pictures late on a box: with `adb shell setprop debug.arc.samples 1` before a start, what the
 * screen's thread is doing is written down every few milliseconds, to `files/samples.txt` in the app's own folder on
 * the shared storage. Off, it is one look at a setting. The names are those of the released app: read them with its
 * mapping.txt. Only code positions are written, nothing the app works with.
 */
object ScreenThreadSamples {
    private const val EVERY_MS = 3L
    private const val DEPTH = 90
    private const val LONGEST_MS = 90_000L

    fun startIfAsked(context: Context) {
        val asked = runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
                .invoke(null, "debug.arc.samples") as? String
        }.getOrNull() == "1"
        if (!asked) return
        val folder = context.getExternalFilesDir(null) ?: return
        val screen = Looper.getMainLooper().thread
        thread(name = "ScreenThreadSamples", isDaemon = true) {
            runCatching {
                File(folder, "samples.txt").bufferedWriter().use { out ->
                    val until = System.nanoTime() + LONGEST_MS * 1_000_000
                    while (System.nanoTime() < until) {
                        val stack = screen.stackTrace
                        val waits = stack.firstOrNull()?.methodName == "nativePollOnce"
                        if (!waits) {
                            out.append("@").append(System.nanoTime().toString()).append('\n')
                            stack.take(DEPTH).forEach { at ->
                                out.append(at.className).append('.').append(at.methodName).append(':')
                                    .append(at.lineNumber.toString()).append('\n')
                            }
                        }
                        Thread.sleep(EVERY_MS)
                    }
                }
            }
        }
    }
}
