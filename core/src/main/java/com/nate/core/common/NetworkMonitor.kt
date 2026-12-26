package com.nate.core.common

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reactive connectivity & rough bandwidth monitor (ported & upgraded from :app).
 * Also seeds ExoPlayer's initial bitrate estimate accurately on slow vs fast links.
 */
@Singleton
class NetworkMonitor @Inject constructor(
    @ApplicationContext context: Context
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    fun isOnline(): Boolean {
        val cm = connectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * Conservative initial ExoPlayer bandwidth hint in bps based on active transport link.
     */
    fun estimatedInitialBitrateBps(): Long {
        val cm = connectivityManager ?: return 6_000_000L
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return 4_000_000L
        val downstreamKbps = caps.linkDownstreamBandwidthKbps
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 12_000_000L
            downstreamKbps >= 15_000 -> 10_000_000L
            downstreamKbps >= 5_000 -> 6_000_000L
            downstreamKbps > 0 -> (downstreamKbps * 700L).coerceIn(1_500_000L, 10_000_000L)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 8_000_000L
            else -> 3_000_000L
        }
    }

    val isOnlineFlow: Flow<Boolean> = callbackFlow {
        val cm = connectivityManager
        if (cm == null) {
            trySend(true)
            awaitClose {}
            return@callbackFlow
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }

            override fun onLost(network: Network) {
                trySend(isOnline())
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                val valid = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                trySend(valid)
            }
        }

        trySend(isOnline())

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        runCatching {
            cm.registerNetworkCallback(request, callback)
        }.onFailure {
            trySend(true)
        }

        awaitClose {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }.distinctUntilChanged()
}
