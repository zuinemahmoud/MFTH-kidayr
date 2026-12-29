package com.example.online

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.URI

object NetworkUtils {
    /**
     * Checks whether an active network connection with internet capability is available.
     * Returns true conservatively if ConnectivityManager cannot be queried.
     */
    fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * Only forward Authorization headers when the redirect stays on the exact same origin host and scheme.
     * Signed CDN targets (e.g., us.aws.cdn.hf.co) can reject forwarded Bearer tokens with HTTP 400/403.
     */
    fun shouldForwardAuthHeader(originUrl: String, currentUrl: String): Boolean {
        return runCatching {
            val origin = URI(originUrl)
            val target = URI(currentUrl)
            val sameScheme = origin.scheme != null && origin.scheme.equals(target.scheme, ignoreCase = true)
            val sameHost = origin.host != null && origin.host.equals(target.host, ignoreCase = true)
            sameScheme && sameHost
        }.getOrDefault(false)
    }
}
