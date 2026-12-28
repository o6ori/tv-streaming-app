package com.nuvio.tv.core.diagnostics

import android.os.Build
import android.util.Log
import java.lang.reflect.Method

/**
 * Lets Compose draw its layers the fast way on Android 9, which the 1 GB sticks run.
 *
 * A moving card, a fade or a page kept ready is a layer. On Android 6 to 8 and from 10 on Compose gives each one a
 * RenderNode. Android 9 has the same RenderNode, but keeps it from apps, so Compose falls back to a whole View for
 * every layer: on the stick, drawing those took more of a late picture's time than anything else.
 *
 * This opens those two classes, and the one [com.nuvio.tv.core.performance.CalmCollection] needs, for this app alone. If it does not work out nothing is lost: Compose
 * tries a RenderNode first and goes back to Views when that fails. `adb shell setprop debug.arc.nodes 0` before a
 * start leaves it out, for comparing.
 */
object FastLayers {
    internal val OPENED = arrayOf("Landroid/view/RenderNode;", "Landroid/view/DisplayListCanvas;", "Ldalvik/system/VMRuntime;")

    fun open() {
        if (!isNeeded(Build.VERSION.SDK_INT, setting())) return
        runCatching {
            val find = Class::class.java.getDeclaredMethod("getDeclaredMethod", String::class.java, arrayOf<Class<*>>().javaClass)
            val runtime = Class.forName("dalvik.system.VMRuntime")
            val current = find.invoke(runtime, "getRuntime", arrayOf<Class<*>>()) as Method
            val exempt = find.invoke(runtime, "setHiddenApiExemptions", arrayOf<Class<*>>(OPENED.javaClass)) as Method
            exempt.invoke(current.invoke(null), OPENED as Any)
        }.onSuccess { Log.i("FastLayers", "open") }.onFailure { Log.w("FastLayers", "not open: ${it.javaClass.simpleName}") }
    }

    internal fun isNeeded(sdk: Int, setting: String?): Boolean = sdk == Build.VERSION_CODES.P && setting != "0"

    private fun setting(): String? = runCatching {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            .invoke(null, "debug.arc.nodes") as? String
    }.getOrNull()
}
