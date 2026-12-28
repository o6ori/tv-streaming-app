package com.nuvio.tv.core.performance

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.profileinstaller.ProfileInstaller
import androidx.profileinstaller.ProfileVerifier
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Has Android compile the app ahead of time once after every install, instead of some night while the box idles.
 *
 * An app put on a stick by the installer screen starts out uncompiled: Android compiles it only from the profile of
 * code it has seen in use, and does that when the box has stood idle long enough, which a stick may never do. Until
 * then the busiest code is compiled again after every start, while the viewer browses. On a 3rd generation stick that
 * made a start take 2.1 s instead of 0.8 s.
 *
 * The profile comes with the app; this puts it in place and asks Android for the same compile step it does by night.
 * That works beside the app, begins only after the remote has rested and nothing plays, and counts from the next start
 * on. Where Android refuses, everything stays as it was.
 */
object CompileOnce {
    private const val TAG = "CompileOnce"
    private const val STORE = "compile_once"
    private const val DONE_FOR = "done_for"
    private const val TRIES_FOR = "tries_for"
    private const val TRIES = "tries"
    private const val MAX_TRIES = 3

    /** How long the remote has to rest first. */
    internal const val REST_MS = 25_000L
    private const val LOOK_EVERY_MS = 5_000L

    private val started = AtomicBoolean(false)

    /** [restedMs]: how long the remote has not been touched. [busy]: whether anything plays. [onScreen]: whether the app is in front. */
    fun start(context: Context, restedMs: () -> Long, busy: () -> Boolean, onScreen: () -> Boolean) {
        if (Build.VERSION.SDK_INT !in Build.VERSION_CODES.O..Build.VERSION_CODES.R) return
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                delay(REST_MS)
                val store = app.getSharedPreferences(STORE, Context.MODE_PRIVATE)
                val install = app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
                val tries = if (store.getLong(TRIES_FOR, 0L) == install) store.getInt(TRIES, 0) else 0
                if (!isDue(store.getLong(DONE_FOR, 0L), install, tries)) return@launch
                // The app may have been closed before the answer to an earlier try came.
                if (tries > 0 && ProfileVerifier.writeProfileVerification(app).isCompiledWithProfile) {
                    store.edit().putLong(DONE_FOR, install).apply()
                    return@launch
                }
                while (!isRightMoment(restedMs(), busy(), onScreen())) delay(LOOK_EVERY_MS)
                store.edit().putLong(TRIES_FOR, install).putInt(TRIES, tries + 1).commit()
                if (putProfileInPlace(app) && compile(app.packageName)) store.edit().putLong(DONE_FOR, install).commit()
            }.onFailure { Log.w(TAG, "not compiled: ${it.javaClass.simpleName} ${it.message.orEmpty().take(80)}") }
        }
    }

    internal fun isDue(doneFor: Long, install: Long, tries: Int): Boolean = doneFor != install && tries < MAX_TRIES

    internal fun isRightMoment(restedMs: Long, busy: Boolean, onScreen: Boolean): Boolean =
        !busy && (!onScreen || restedMs >= REST_MS)

    private fun putProfileInPlace(app: Context): Boolean {
        // Says nothing at all when the library has already put it there after this install.
        var answer = ProfileInstaller.RESULT_ALREADY_INSTALLED
        ProfileInstaller.writeProfile(app, Runnable::run, object : ProfileInstaller.DiagnosticsCallback {
            override fun onDiagnosticReceived(code: Int, data: Any?) = Unit
            override fun onResultReceived(code: Int, data: Any?) { answer = code }
        })
        val ready = answer == ProfileInstaller.RESULT_INSTALL_SUCCESS || answer == ProfileInstaller.RESULT_ALREADY_INSTALLED
        Log.i(TAG, "profile ready=$ready code=$answer")
        return ready
    }

    private fun compile(packageName: String): Boolean {
        val from = SystemClock.elapsedRealtime()
        val answer = runCatching { byCommand(packageName) }
            .getOrElse { "${it.javaClass.simpleName} ${it.message.orEmpty().take(120)}" }
        Log.i(TAG, "command: $answer, ${SystemClock.elapsedRealtime() - from} ms")
        if (answer.startsWith("Success")) return true
        val done = runCatching { byService(packageName) }.onFailure { Log.i(TAG, "service: ${it.cause ?: it}") }.getOrDefault(false)
        Log.i(TAG, "service: $done, ${SystemClock.elapsedRealtime() - from} ms")
        return done
    }

    private fun byCommand(packageName: String): String {
        val run = ProcessBuilder("/system/bin/cmd", "package", "compile", "-m", "speed-profile", "-f", packageName)
            .redirectErrorStream(true).start()
        return run.inputStream.bufferedReader().use { it.readText() }.trim().ifEmpty { "exit ${run.waitFor()}" }
    }

    /** The same request without the command line program, for a box that keeps apps from running it. */
    private fun byService(packageName: String): Boolean {
        val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "package")
        val manager = Class.forName("android.content.pm.IPackageManager\$Stub")
            .getMethod("asInterface", android.os.IBinder::class.java).invoke(null, binder)
        val yes = java.lang.Boolean.TYPE
        val text = String::class.java
        val call = Class.forName("android.content.pm.IPackageManager").methods.first { it.name == "performDexOptMode" }
        val given: List<Any?> = when (call.parameterTypes.toList()) {
            listOf(text, yes, text, yes, yes, text) -> listOf(packageName, true, "speed-profile", true, true, null)
            listOf(text, yes, text, yes) -> listOf(packageName, true, "speed-profile", true)
            else -> return false
        }
        return call.invoke(manager, *given.toTypedArray()) == true
    }
}
