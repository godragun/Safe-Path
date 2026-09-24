# SafePath ESP32-CAM Disaster Observation Nodes

Offline-first local camera workflow:

```
Phone  --BLE discover-->  SafePath-CAM-00N
Phone  --Wi-Fi SoftAP-->  SSID SafePath-CAM-00N / SafePath123
Phone  --HTTP---------->  http://192.168.4.1/status
Phone  --HTTP JPEG----->  http://192.168.4.1/capture
```

Bluetooth is used **only** for discovery. JPEG frames are never sent over BLE.

## Entry

Home → **Nearby SafePath Nodes** → Scan → Connect → Camera screen.

## Firmware expectations

- BLE advertise name: `SafePath-CAM-001` (or 002, 003, …)
- Optional BLE service UUID: `0000FFC1-0000-1000-8000-00805F9B34FB`
- SoftAP SSID = device name, password `SafePath123`, IP `192.168.4.1`
- `GET /status` → JSON
- `GET /capture` → `image/jpeg`

## Android notes

- targetSdk 34: runtime `BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT` (and location on API ≤30)
- Wi-Fi join uses `WifiNetworkSpecifier` on API 29+; otherwise manual Wi-Fi Settings
- Cleartext HTTP allowed for `192.168.4.1` via `network_security_config.xml`
