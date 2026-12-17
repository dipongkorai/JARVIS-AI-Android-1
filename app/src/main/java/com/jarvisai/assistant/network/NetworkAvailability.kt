package com.jarvisai.assistant.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build

/** Reports validated internet access; transport availability alone does not imply internet. */
class NetworkAvailability(context: Context) {
    private val appContext = context.applicationContext

    fun hasValidatedInternet(): Boolean {
        return runCatching {
            val manager = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val network = manager.activeNetwork ?: return false
                val capabilities = manager.getNetworkCapabilities(network) ?: return false
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            } else {
                @Suppress("DEPRECATION")
                manager.activeNetworkInfo?.isConnected == true
            }
        }.getOrDefault(false)
    }
}
