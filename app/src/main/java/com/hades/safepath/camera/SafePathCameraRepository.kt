package com.hades.safepath.camera

import android.graphics.Bitmap
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class CameraSessionUi(
    val node: SafePathCameraNode? = null,
    val status: CameraStatusResponse? = null,
    val bitmap: Bitmap? = null,
    val lastUpdatedMs: Long? = null,
    val busy: Boolean = false,
    val message: String? = null,
    val connected: Boolean = false,
    val wifiHint: String? = null
)

/**
 * Orchestrates BLE discovery → SoftAP Wi‑Fi → local HTTP status/capture.
 * Offline-first: no cloud dependency.
 */
@Singleton
class SafePathCameraRepository @Inject constructor(
    private val bleScanner: SafePathBleScanner,
    private val wifiConnector: SafePathCameraWifiConnector,
    private val api: SafePathCameraApi
) {
    val discoveredNodes = bleScanner.nodes
    val scanning = bleScanner.scanning
    val scanError = bleScanner.error

    private val _session = MutableStateFlow(CameraSessionUi())
    val session: StateFlow<CameraSessionUi> = _session.asStateFlow()

    fun startScan() = bleScanner.startScan()
    fun stopScan() = bleScanner.stopScan()
    fun isBluetoothEnabled() = bleScanner.isBluetoothEnabled()
    fun hasScanPermission() = bleScanner.hasScanPermission()
    fun clearScanError() = bleScanner.clearError()

    fun selectNode(node: SafePathCameraNode) {
        _session.value = CameraSessionUi(
            node = node.copy(connectionState = CameraConnectionState.CONNECTING_WIFI),
            wifiHint = "Connect to ${node.wifiSsid} Wi-Fi to access this camera."
        )
    }

    suspend fun connectSelected(): CameraSessionUi {
        val node = _session.value.node
            ?: return _session.value.copy(message = "No camera node selected.")
        _session.value = _session.value.copy(
            busy = true,
            message = "Connecting to ${node.wifiSsid}…",
            wifiHint = "Connect to ${node.wifiSsid} Wi-Fi to access this camera."
        )
        return when (val wifi = wifiConnector.connect(node.wifiSsid, node.wifiPassword)) {
            is WifiConnectResult.Connected -> {
                when (val statusResult = api.fetchStatus(wifi.network, node.wifiIp)) {
                    is CameraApiResult.Ok -> {
                        val status = statusResult.value
                        val merged = mergeStatus(node, status).copy(
                            connectionState = CameraConnectionState.STATUS_OK
                        )
                        _session.value = CameraSessionUi(
                            node = merged,
                            status = status,
                            connected = true,
                            busy = false,
                            message = "Camera Connected",
                            wifiHint = null
                        )
                        _session.value
                    }
                    is CameraApiResult.Err -> {
                        _session.value = _session.value.copy(
                            connected = true,
                            busy = false,
                            message = statusResult.message,
                            node = node.copy(connectionState = CameraConnectionState.WIFI_CONNECTED)
                        )
                        _session.value
                    }
                }
            }
            is WifiConnectResult.NeedsManualJoin -> {
                _session.value = _session.value.copy(
                    busy = false,
                    connected = false,
                    message = wifi.message,
                    wifiHint = wifi.message,
                    node = node.copy(connectionState = CameraConnectionState.AVAILABLE)
                )
                _session.value
            }
            is WifiConnectResult.Failed -> {
                _session.value = _session.value.copy(
                    busy = false,
                    connected = false,
                    message = wifi.message,
                    node = node.copy(connectionState = CameraConnectionState.ERROR)
                )
                _session.value
            }
        }
    }

    fun openWifiSettings() = wifiConnector.openWifiSettings()

    suspend fun refreshStatus(): CameraSessionUi {
        val node = _session.value.node ?: return _session.value
        _session.value = _session.value.copy(busy = true, message = "Checking camera status…")
        val network = wifiConnector.currentNetwork()
        return when (val result = api.fetchStatus(network, node.wifiIp)) {
            is CameraApiResult.Ok -> {
                val status = result.value
                val merged = mergeStatus(node, status).copy(
                    connectionState = CameraConnectionState.STATUS_OK
                )
                _session.value = _session.value.copy(
                    node = merged,
                    status = status,
                    connected = status.isOnline || true,
                    busy = false,
                    message = if (status.isOnline) "Camera Online" else "Camera status received",
                    wifiHint = null
                )
                _session.value
            }
            is CameraApiResult.Err -> {
                _session.value = _session.value.copy(
                    busy = false,
                    connected = false,
                    message = result.message,
                    node = node.copy(connectionState = CameraConnectionState.DISCONNECTED)
                )
                _session.value
            }
        }
    }

    suspend fun captureImage(): CameraSessionUi {
        val node = _session.value.node ?: return _session.value
        _session.value = _session.value.copy(busy = true, message = "Capturing…")
        val network = wifiConnector.currentNetwork()
        return when (val result = api.captureJpeg(network, node.wifiIp)) {
            is CameraApiResult.Ok -> {
                val previous = _session.value.bitmap
                _session.value = _session.value.copy(
                    bitmap = result.value,
                    lastUpdatedMs = System.currentTimeMillis(),
                    busy = false,
                    connected = true,
                    message = "Image captured",
                    node = node.copy(connectionState = CameraConnectionState.IMAGE_READY)
                )
                if (previous != null && previous !== result.value && !previous.isRecycled) {
                    try {
                        previous.recycle()
                    } catch (_: Exception) {
                    }
                }
                _session.value
            }
            is CameraApiResult.Err -> {
                Log.w(TAG, "capture: ${result.message}")
                _session.value = _session.value.copy(
                    busy = false,
                    message = result.message
                )
                _session.value
            }
        }
    }

    fun disconnect() {
        wifiConnector.disconnect()
        val node = _session.value.node
        _session.value = CameraSessionUi(
            node = node?.copy(connectionState = CameraConnectionState.DISCONNECTED),
            connected = false,
            message = "Node disconnected",
            wifiHint = node?.let { "Connect to ${it.wifiSsid} Wi-Fi to access this camera." }
        )
    }

    fun clearSessionMessage() {
        _session.value = _session.value.copy(message = null)
    }

    private fun mergeStatus(
        node: SafePathCameraNode,
        status: CameraStatusResponse
    ): SafePathCameraNode {
        return node.copy(
            nodeId = status.nodeId?.takeIf { it.isNotBlank() } ?: node.nodeId,
            deviceName = status.deviceName?.takeIf { it.isNotBlank() } ?: node.deviceName,
            wifiSsid = status.wifiSsid?.takeIf { it.isNotBlank() } ?: node.wifiSsid,
            wifiIp = status.ip?.takeIf { it.isNotBlank() } ?: node.wifiIp,
            nodeType = status.nodeType?.takeIf { it.isNotBlank() } ?: node.nodeType,
            camera = status.camera ?: node.camera,
            latitude = status.latitude ?: node.latitude,
            longitude = status.longitude ?: node.longitude,
            temperature = status.temperature ?: node.temperature,
            humidity = status.humidity ?: node.humidity,
            pressure = status.pressure ?: node.pressure,
            battery = status.battery ?: node.battery,
            waterLevel = status.waterLevel ?: node.waterLevel
        )
    }

    companion object {
        private const val TAG = "CameraRepository"
    }
}
