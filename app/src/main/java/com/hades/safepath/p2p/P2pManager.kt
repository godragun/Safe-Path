package com.hades.safepath.p2p

/**
 * Stub for Bluetooth / Wi-Fi Direct peer-to-peer fallback communication.
 *
 * Required permissions:
 *   BLUETOOTH, BLUETOOTH_ADMIN (API ≤30), BLUETOOTH_CONNECT,
 *   BLUETOOTH_SCAN, BLUETOOTH_ADVERTISE (API 31+),
 *   ACCESS_FINE_LOCATION (Wi-Fi Direct peer discovery, all API levels)
 */
class P2pManager {
    fun discoverBluetoothDevices(): Nothing = throw NotImplementedError("P2P stub — not yet implemented")
    fun formWifiDirectGroup(): Nothing = throw NotImplementedError("P2P stub — not yet implemented")
}
