package com.techvisiondz.techyshare.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build

/**
 * Reads the real device state (granted permissions, Wi-Fi, location services,
 * hardware features) and turns it into a [PermissionEvaluation].
 *
 * All probes are defensive: a failed read must never produce a false
 * "permission denied" claim, so unknown values fall back to permissive.
 */
object PermissionEnvironment {

    fun probe(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
        permanentlyDeniedPermissions: Set<String> = emptySet()
    ): PermissionEvaluation {
        val granted = PermissionManager.grantedPermissions(
            context,
            PermissionManager.allCandidatePermissions()
        )
        return PermissionEvaluator.evaluate(
            PermissionEnvironmentSnapshot(
                sdkInt = sdkInt,
                grantedPermissions = granted,
                wifiEnabled = readWifiEnabled(context),
                locationServicesEnabled = readLocationServicesEnabled(context),
                wifiDirectSupported = readWifiDirectSupported(context),
                bluetoothSupported = readBluetoothSupported(context),
                bluetoothEnabled = readBluetoothEnabled(context, sdkInt, granted),
                permanentlyDeniedPermissions = permanentlyDeniedPermissions
            )
        )
    }

    /** Requires the (install-time) ACCESS_WIFI_STATE permission only. */
    private fun readWifiEnabled(context: Context): Boolean {
        return try {
            val wifiManager = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifiManager?.isWifiEnabled ?: true
        } catch (_: SecurityException) {
            true
        } catch (_: Exception) {
            true
        }
    }

    private fun readLocationServicesEnabled(context: Context): Boolean {
        return try {
            val locationManager = context.applicationContext
                .getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            locationManager?.let { lm ->
                // isLocationEnabled (API 28+) reflects the master Location
                // switch; the per-provider check misses devices where only
                // the fused provider is enabled.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    lm.isLocationEnabled
                } else {
                    lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                        lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                }
            } ?: true
        } catch (_: Exception) {
            true
        }
    }

    private fun readWifiDirectSupported(context: Context): Boolean {
        return try {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
        } catch (_: Exception) {
            true
        }
    }

    private fun readBluetoothSupported(context: Context): Boolean {
        return try {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)
        } catch (_: Exception) {
            true
        }
    }

    /** BluetoothAdapter.isEnabled needs BLUETOOTH_CONNECT on Android 12+. */
    @SuppressLint("InlinedApi")
    private fun readBluetoothEnabled(
        context: Context,
        sdkInt: Int,
        granted: Set<String>
    ): Boolean {
        val adapter = try {
            @Suppress("DEPRECATION")
            BluetoothAdapter.getDefaultAdapter()
        } catch (_: Exception) {
            null
        } ?: return false
        val connectGranted = sdkInt < Build.VERSION_CODES.S ||
            Manifest.permission.BLUETOOTH_CONNECT in granted
        if (!connectGranted) return true // unknown yet; never mislabel as "disabled"
        return try {
            adapter.isEnabled
        } catch (_: SecurityException) {
            true
        }
    }
}
