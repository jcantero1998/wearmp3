package com.wearmp3.wear.transfer

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

interface WifiNetworkSession : Closeable

interface WifiNetworkProvider {
    suspend fun acquireWifi(timeoutMs: Long = DEFAULT_WIFI_TIMEOUT_MS): WifiNetworkSession?

    companion object {
        const val DEFAULT_WIFI_TIMEOUT_MS = 12_000L
    }
}

/**
 * Explicitly requests a high-bandwidth `TRANSPORT_WIFI` network on Wear OS and binds
 * the process to it for fast HTTP pull transfers. Guarantees unbinding and callback
 * cleanup on close, timeout, or cancellation.
 */
class AndroidWifiNetworkProvider(context: Context) : WifiNetworkProvider {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    override suspend fun acquireWifi(timeoutMs: Long): WifiNetworkSession? {
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            .build()

        var acquiredCallback: ConnectivityManager.NetworkCallback? = null
        val closed = AtomicBoolean(false)

        fun cleanup(callback: ConnectivityManager.NetworkCallback?) {
            if (!closed.compareAndSet(false, true)) return
            runCatching { connectivityManager.bindProcessToNetwork(null) }
            if (callback != null) {
                runCatching { connectivityManager.unregisterNetworkCallback(callback) }
            }
        }

        val network: Network? = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { continuation ->
                val resumed = AtomicBoolean(false)
                val callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        if (resumed.compareAndSet(false, true)) {
                            connectivityManager.bindProcessToNetwork(network)
                            continuation.resume(network)
                        }
                    }

                    override fun onUnavailable() {
                        if (resumed.compareAndSet(false, true)) {
                            continuation.resume(null)
                        }
                    }

                    override fun onLost(network: Network) {
                        if (resumed.compareAndSet(false, true)) {
                            continuation.resume(null)
                        }
                    }
                }
                acquiredCallback = callback
                continuation.invokeOnCancellation {
                    cleanup(callback)
                }
                try {
                    connectivityManager.requestNetwork(request, callback, timeoutMs.toInt().coerceAtLeast(1_000))
                } catch (_: Throwable) {
                    if (resumed.compareAndSet(false, true)) {
                        continuation.resume(null)
                    }
                }
            }
        }

        if (network == null) {
            cleanup(acquiredCallback)
            return null
        }

        return object : WifiNetworkSession {
            override fun close() {
                cleanup(acquiredCallback)
            }
        }
    }
}
