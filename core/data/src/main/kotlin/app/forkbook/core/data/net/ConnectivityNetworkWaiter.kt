package app.forkbook.core.data.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import app.forkbook.core.network.NetworkWaiter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Waits for a validated internet connection, so a retry survives a Wi-Fi ↔ mobile switch. From Forkcast. */
class ConnectivityNetworkWaiter(context: Context) : NetworkWaiter {

    private val cm = context.getSystemService(ConnectivityManager::class.java)

    fun isOnline(): Boolean {
        val manager = cm ?: return true
        return isOnline(manager.getNetworkCapabilities(manager.activeNetwork))
    }

    override suspend fun awaitOnline(timeoutMs: Long): Boolean {
        val manager = cm ?: return true
        if (isOnline(manager.getNetworkCapabilities(manager.activeNetwork))) return true
        val online = CompletableDeferred<Unit>()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (isOnline(caps)) online.complete(Unit)
            }
        }
        return try {
            manager.registerDefaultNetworkCallback(callback)
            withTimeoutOrNull(timeoutMs) { online.await() } != null
        } catch (_: RuntimeException) {
            true
        } finally {
            runCatching { manager.unregisterNetworkCallback(callback) }
        }
    }

    private fun isOnline(caps: NetworkCapabilities?): Boolean =
        caps != null &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
