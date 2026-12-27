package com.nuvio.tv.core.runtime

import android.app.Activity
import android.app.Application
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

/** This app does not run downloaded extensions, so there is no extension runtime to start. */
object PluginRuntimeHooks {
    val started: Boolean get() = false

    fun youTubeTlsTest(): Pair<SSLSocketFactory, X509TrustManager>? = null
    fun onApplicationCreate(application: Application) = Unit
    fun ensureCloudstreamInitialized() = Unit
    fun onActivityCreate(activity: Activity) = Unit
    fun onActivityDestroy(activity: Activity) = Unit
}
