package com.example.data.connectivity

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

data class ConnectivityStatus(
  val isOnline: Boolean,
  val transportLabel: String,
)

class ConnectivityMonitor(context: Context) {
  private val connectivityManager =
    context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

  val status: Flow<ConnectivityStatus> = callbackFlow {
    trySend(currentStatus())

    val callback = object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        trySend(currentStatus())
      }

      override fun onLost(network: Network) {
        trySend(currentStatus())
      }

      override fun onCapabilitiesChanged(
        network: Network,
        networkCapabilities: NetworkCapabilities,
      ) {
        trySend(currentStatus())
      }
    }

    val request = NetworkRequest.Builder()
      .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
      .build()

    runCatching { connectivityManager.registerNetworkCallback(request, callback) }

    awaitClose {
      runCatching { connectivityManager.unregisterNetworkCallback(callback) }
    }
  }.distinctUntilChanged()

  fun currentStatus(): ConnectivityStatus {
    val active = connectivityManager.activeNetwork
    val caps = active?.let { connectivityManager.getNetworkCapabilities(it) }
    val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

    val transport = when {
      caps == null -> "Offline"
      caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
      caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
      caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
      hasInternet -> "Connected"
      else -> "No internet"
    }

    return ConnectivityStatus(
      isOnline = hasInternet,
      transportLabel = if (hasInternet) transport else "Offline",
    )
  }
}
