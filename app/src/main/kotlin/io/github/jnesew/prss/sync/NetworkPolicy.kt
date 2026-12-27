package io.github.jnesew.prss.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

internal class NetworkPolicy(private val context: Context) {
    fun allows(policy: String): Boolean {
        if (policy == "never") return false
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        return policy != "wifi" ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }
}
