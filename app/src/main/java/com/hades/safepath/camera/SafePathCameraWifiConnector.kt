package com.hades.safepath.camera

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.provider.Settings
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

sealed class WifiConnectResult {
    data class Connected(val network: Network) : WifiConnectResult()
    data class NeedsManualJoin(val ssid: String, val password: String, val message: String) :
        WifiConnectResult()

    data class Failed(val message: String) : WifiConnectResult()
}

/**
 * Connects to the ESP32-CAM SoftAP without requiring internet.
 * On Android 10+ uses WifiNetworkSpecifier (local-only, ephemeral).
 * Older devices / failures fall back to a clear manual Wi‑Fi settings flow.
 */
@Singleton
class SafePathCameraWifiConnector @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    @Volatile
    private var boundNetwork: Network? = null

    @Volatile
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun currentNetwork(): Network? = boundNetwork

    suspend fun connect(ssid: String, password: String): WifiConnectResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return WifiConnectResult.NeedsManualJoin(
                ssid = ssid,
                password = password,
                message = "Connect to $ssid Wi-Fi to access this camera."
            )
        }
        return withContext(Dispatchers.Main) {
            disconnectInternal()
            val result = withTimeoutOrNull(25_000L) {
                requestSpecifier(ssid, password)
            }
            when (result) {
                is WifiConnectResult.Connected -> {
                    boundNetwork = result.network
                    // Prefer per-connection HTTP via Network.openConnection — avoid
                    // binding the whole process so normal internet apps keep working.
                    result
                }
                is WifiConnectResult.Failed -> result
                is WifiConnectResult.NeedsManualJoin -> result
                null -> WifiConnectResult.NeedsManualJoin(
                    ssid = ssid,
                    password = password,
                    message = "Connect to $ssid Wi-Fi to access this camera."
                )
            }
        }
    }

    fun openWifiSettings() {
        val intent = Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun disconnect() {
        disconnectInternal()
    }

    private fun disconnectInternal() {
        try {
            callback?.let { connectivityManager.unregisterNetworkCallback(it) }
        } catch (_: Exception) {
        }
        callback = null
        boundNetwork = null
        try {
            connectivityManager.bindProcessToNetwork(null)
        } catch (_: Exception) {
        }
    }

    private suspend fun requestSpecifier(
        ssid: String,
        password: String
    ): WifiConnectResult = suspendCancellableCoroutine { cont ->
        try {
            val specifier = WifiNetworkSpecifier.Builder()
                .setSsid(ssid)
                .setWpa2Passphrase(password)
                .build()
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(specifier)
                .build()

            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (cont.isActive) {
                        cont.resume(WifiConnectResult.Connected(network))
                    }
                }

                override fun onUnavailable() {
                    if (cont.isActive) {
                        cont.resume(
                            WifiConnectResult.NeedsManualJoin(
                                ssid = ssid,
                                password = password,
                                message = "Connect to $ssid Wi-Fi to access this camera."
                            )
                        )
                    }
                }

                override fun onLost(network: Network) {
                    if (boundNetwork == network) {
                        boundNetwork = null
                        Log.i(TAG, "Camera Wi-Fi lost")
                    }
                }
            }
            callback = cb
            connectivityManager.requestNetwork(request, cb)
            cont.invokeOnCancellation { disconnectInternal() }
        } catch (t: Throwable) {
            Log.e(TAG, "requestNetwork failed", t)
            if (cont.isActive) {
                cont.resume(
                    WifiConnectResult.NeedsManualJoin(
                        ssid = ssid,
                        password = password,
                        message = "Connect to $ssid Wi-Fi to access this camera."
                    )
                )
            }
        }
    }

    companion object {
        private const val TAG = "CameraWifiConnector"
    }
}
