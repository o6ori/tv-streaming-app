package com.nuvio.tv.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import coil3.annotation.ExperimentalCoilApi
import coil3.network.CacheStrategy
import coil3.network.ConnectivityChecker
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.Call
import okhttp3.OkHttpClient

/**
 * Coil's default checker only looks at [NetworkCapabilities.NET_CAPABILITY_INTERNET] on the
 * active network. A DNS VPN is that network and omits the capability, so Coil sends
 * `only-if-cached` and OkHttp answers HTTP 504. Treat a VPN transport as online. No active
 * network stays offline so a miss still fails locally instead of occupying the image dispatcher.
 */
internal fun imageNetworkIsOnline(
    activeNetworkPresent: Boolean,
    capabilitiesPresent: Boolean,
    hasInternet: Boolean,
    isVpn: Boolean,
): Boolean {
    if (!activeNetworkPresent || !capabilitiesPresent) return false
    return hasInternet || isVpn
}

private const val ONLINE_HOLDS_MS = 3_000L

@OptIn(ExperimentalCoilApi::class)
internal fun imageConnectivityChecker(context: Context): ConnectivityChecker {
    val manager = context.getSystemService(ConnectivityManager::class.java)
        ?: return ConnectivityChecker.ONLINE
    // Every picture asks, and each question goes to another process twice. Being online holds for a moment; being offline
    // is asked again each time, so a network that comes back is used at once.
    val onlineAt = java.util.concurrent.atomic.AtomicLong(Long.MIN_VALUE)
    return ConnectivityChecker {
        val now = android.os.SystemClock.elapsedRealtime()
        val last = onlineAt.get()
        if (last != Long.MIN_VALUE && now - last < ONLINE_HOLDS_MS) return@ConnectivityChecker true
        val online = runCatching { manager.imageNetworkIsOnline() }.getOrDefault(true)
        onlineAt.set(if (online) now else Long.MIN_VALUE)
        online
    }
}

@OptIn(ExperimentalCoilApi::class)
internal fun imageNetworkFetcherFactory(
    callFactory: () -> Call.Factory = ::OkHttpClient,
    cacheStrategy: () -> CacheStrategy = { CacheStrategy.DEFAULT },
) = OkHttpNetworkFetcherFactory(
    callFactory = callFactory,
    cacheStrategy = cacheStrategy,
    connectivityChecker = ::imageConnectivityChecker,
)

private fun ConnectivityManager.imageNetworkIsOnline(): Boolean {
    val network = activeNetwork
    val capabilities = network?.let { getNetworkCapabilities(it) }
    return imageNetworkIsOnline(
        activeNetworkPresent = network != null,
        capabilitiesPresent = capabilities != null,
        hasInternet = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
        isVpn = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true,
    )
}
