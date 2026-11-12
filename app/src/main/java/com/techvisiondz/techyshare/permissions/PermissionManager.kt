package com.techvisiondz.techyshare.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Centralized, version-aware permission logic for Techy Share.
 *
 * The pure evaluation functions ([requiredWifiRuntimePermissions],
 * [missingWifiPermissions], ...) take an explicit `sdkInt` and a set of granted
 * permissions so that they can be unit tested without an Android device.
 *
 * Android version rules implemented here (matching AndroidManifest.xml):
 *
 *  - Wi-Fi Direct (API 26-32): ACCESS_FINE_LOCATION (requested together with
 *    ACCESS_COARSE_LOCATION) is the runtime requirement for P2P discovery.
 *  - Wi-Fi Direct (API 33+): NEARBY_WIFI_DEVICES with the `neverForLocation`
 *    flag replaces the location requirement. ACCESS_FINE_LOCATION is NOT
 *    required on API 33+ (the manifest caps it at maxSdkVersion="32").
 *  - Bluetooth (API 31+): BLUETOOTH_SCAN + BLUETOOTH_CONNECT are runtime
 *    dangerous permissions.
 *  - Bluetooth (API 26-30): BLUETOOTH / BLUETOOTH_ADMIN are install-time
 *    ("normal") permissions, so no runtime request is required.
 */
object PermissionManager {

    /** All runtime permissions the Wi-Fi transport needs for the given SDK level. */
    @SuppressLint("InlinedApi")
    fun requiredWifiRuntimePermissions(sdkInt: Int): List<String> {
        return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            listOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        }
    }

    /**
     * Runtime permissions the Bluetooth transport needs for the given SDK level.
     * Empty below Android 12: BLUETOOTH/BLUETOOTH_ADMIN are install-time there.
     */
    @SuppressLint("InlinedApi")
    fun requiredBluetoothRuntimePermissions(sdkInt: Int): List<String> {
        return if (sdkInt >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            emptyList()
        }
    }

    /** Permissions from the Wi-Fi set that are not granted. */
    fun missingWifiPermissions(sdkInt: Int, granted: Set<String>): List<String> {
        return requiredWifiRuntimePermissions(sdkInt).filterNot { it in granted }
    }

    /** Permissions from the Bluetooth set that are not granted. */
    fun missingBluetoothPermissions(sdkInt: Int, granted: Set<String>): List<String> {
        return requiredBluetoothRuntimePermissions(sdkInt).filterNot { it in granted }
    }

    /** Union of every runtime permission the app may ever request (all API levels). */
    fun allCandidatePermissions(): List<String> {
        return (requiredWifiRuntimePermissions(Int.MAX_VALUE) +
            requiredWifiRuntimePermissions(Build.VERSION_CODES.BASE) +
            requiredBluetoothRuntimePermissions(Int.MAX_VALUE)).distinct()
    }

    fun grantedPermissions(context: Context, permissions: List<String>): Set<String> {
        return permissions.filter {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }.toSet()
    }

    /** True when every Wi-Fi Direct runtime permission for this device is granted. */
    fun hasRequiredWifiPermissions(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): Boolean {
        return missingWifiPermissions(
            sdkInt,
            grantedPermissions(context, requiredWifiRuntimePermissions(sdkInt))
        ).isEmpty()
    }

    /** True when every Bluetooth runtime permission for this device is granted. */
    fun hasRequiredBluetoothPermissions(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): Boolean {
        val required = requiredBluetoothRuntimePermissions(sdkInt)
        if (required.isEmpty()) return true
        return missingBluetoothPermissions(
            sdkInt,
            grantedPermissions(context, required)
        ).isEmpty()
    }

    fun hasPermission(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
