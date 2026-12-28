package com.nuvio.tv.core.diagnostics

import androidx.compose.runtime.ComposeRuntimeFlags
import androidx.compose.runtime.ExperimentalComposeApi

/** For comparing on a box: `adb shell setprop debug.arc.composer link` before a start uses Compose's newer way of keeping what it built. */
object ComposerChoice {
    @OptIn(ExperimentalComposeApi::class)
    fun apply() {
        val asked = runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.arc.composer") as? String
        }.getOrNull()
        if (asked == "link") ComposeRuntimeFlags.isLinkBufferComposerEnabled = true
    }
}
