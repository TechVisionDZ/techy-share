package com.techvisiondz.techyshare.connectivity

/**
 * Technical Evaluation of Local Transfer Strategies for Techy Share
 *
 * -----------------------------------------------------------------------------------------
 * Feature                | Wi-Fi Direct (Wi-Fi P2P)       | Nearby Connections API | Bluetooth RFCOMM
 * -----------------------------------------------------------------------------------------
 * Speed / Throughput     | Ultra High (50-300+ Mbps)      | High (Adaptive)        | Low (1-2 Mbps)
 * Play Services Required | NO (100% Native AOSP)          | YES (Play Services)    | NO (100% Native AOSP)
 * Off-Grid / Offline     | YES (Zero Cloud/Internet)      | Partial (Needs GMS)    | YES (Zero Cloud/Internet)
 * Discovery Complexity   | Medium (WifiP2pManager)        | Low (High Level API)   | Low (BluetoothAdapter)
 * Permissions (SDK 31+)  | NEARBY_WIFI_DEVICES, LOCATION  | NEARBY_WIFI_DEVICES    | BLUETOOTH_CONNECT/SCAN
 * -----------------------------------------------------------------------------------------
 *
 * Evaluation Decision:
 * 1. Primary Strategy: Android Wi-Fi Direct (WifiP2pManager)
 *    - Techy Share guarantees 100% offline, privacy-first Operation without Play Services lock-in.
 *    - High-speed transfers (multi-gigabyte files, videos, APKs) require Wi-Fi speeds.
 *
 * 2. Secondary Strategy: Bluetooth RFCOMM
 *    - Essential fallback for low-power pairing and transfer of smaller files.
 *    - Works universally on all Android devices even when Wi-Fi is disabled or unavailable.
 */
object ConnectivityEvaluation {
    const val PRIMARY_STRATEGY = "Wi-Fi Direct (Native AOSP)"
    const val SECONDARY_STRATEGY = "Bluetooth RFCOMM"
    const val PLAY_SERVICES_DEPENDENCY = false
}
