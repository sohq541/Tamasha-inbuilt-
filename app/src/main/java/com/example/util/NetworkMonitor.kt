package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

object NetworkMonitor {

  fun isOnline(context: Context): Boolean {
    val connectivityManager =
      context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val network = connectivityManager.activeNetwork ?: return false
    val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
    val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    val isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    return hasInternet && isValidated
  }

  fun observeConnectivity(context: Context): Flow<Boolean> =
    callbackFlow {
        val connectivityManager =
          context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (connectivityManager == null) {
          trySend(false)
          close()
          return@callbackFlow
        }

        trySend(isOnline(context))

        val callback =
          object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
              trySend(isOnline(context))
            }

            override fun onCapabilitiesChanged(
              network: Network,
              networkCapabilities: NetworkCapabilities,
            ) {
              val online =
                networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                  networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
              trySend(online)
            }

            override fun onLost(network: Network) {
              trySend(isOnline(context))
            }

            override fun onUnavailable() {
              trySend(false)
            }
          }

        try {
          connectivityManager.registerDefaultNetworkCallback(callback)
        } catch (_: SecurityException) {
          trySend(isOnline(context))
        }

        awaitClose {
          try {
            connectivityManager.unregisterNetworkCallback(callback)
          } catch (_: IllegalArgumentException) {
            // Already unregistered
          }
        }
      }
      .distinctUntilChanged()
}
