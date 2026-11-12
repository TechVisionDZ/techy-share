package com.techvisiondz.techyshare.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import com.techvisiondz.techyshare.notifications.NotificationAccessStatus

/**
 * Pure presentation model for the Settings → Permissions page.
 *
 * Derives the visible permission rows from a device snapshot without any
 * Android dependencies, so the exact same logic is unit tested and rendered.
 *
 * Key rules (mirroring [PermissionManager] and AndroidManifest.xml):
 *  - Android 13+ (API 33): NEARBY_WIFI_DEVICES replaces the location pair.
 *  - Android 12 and below: ACCESS_FINE/COARSE_LOCATION are required.
 *  - Android 12+ (API 31): BLUETOOTH_SCAN/CONNECT are runtime permissions;
 *    below that Bluetooth permissions are install-time → NOT_REQUIRED.
 *  - Notifications: POST_NOTIFICATIONS is a runtime permission only on 13+.
 */
object PermissionStatusPresenter {

    /** What the UI shows for one row. */
    enum class RowStatus {
        /** Granted on this device. */
        GRANTED,

        /** Runtime permission exists but was not granted yet. */
        NOT_GRANTED,

        /** The user picked "Don't ask again"; only App Settings can recover. */
        PERMANENTLY_DENIED,

        /**
         * The permission is not needed on this Android version (e.g. Bluetooth
         * install-time below API 31, POST_NOTIFICATIONS below API 33).
         */
        NOT_REQUIRED
    }

    /** Stable row identifiers for the UI. */
    enum class RowId { WIFI, BLUETOOTH, NOTIFICATIONS }

    data class Row(
        val id: RowId,
        val titleRes: Int,
        val explanationRes: Int,
        val status: RowStatus,
        /** True when a runtime request dialog may be launched right now. */
        val requestable: Boolean,
        /** True when the "Open App Settings" action should be offered. */
        val openSettings: Boolean
    )

    data class Snapshot(
        val sdkInt: Int,
        val grantedPermissions: Set<String>,
        val permanentlyDeniedPermissions: Set<String>,
        /**
         * Notification access as evaluated by NotificationAccessEvaluator:
         * GRANTED / NEEDS_PERMISSION / PERMANENTLY_DENIED / BLOCKED_IN_SYSTEM /
         * NOT_REQUIRED.
         */
        val notificationAccess: NotificationAccessStatus,
        /**
         * Whether the POST_NOTIFICATIONS runtime permission itself is granted
         * (always true below Android 13). Distinguishes "system toggle off"
         * from "permission still missing" when access is BLOCKED_IN_SYSTEM.
         */
        val notificationPermissionGranted: Boolean =
            sdkInt < Build.VERSION_CODES.TIRAMISU
    )

    fun rows(snapshot: Snapshot): List<Row> = listOf(
        wifiRow(snapshot),
        bluetoothRow(snapshot),
        notificationsRow(snapshot)
    )

    private fun wifiRow(snapshot: Snapshot): Row {
        val required = PermissionManager.requiredWifiRuntimePermissions(snapshot.sdkInt)
        val missing = required.filterNot { it in snapshot.grantedPermissions }
        val denied = required.filter { it in snapshot.permanentlyDeniedPermissions }
        val status = when {
            missing.isEmpty() -> RowStatus.GRANTED
            denied.isNotEmpty() -> RowStatus.PERMANENTLY_DENIED
            else -> RowStatus.NOT_GRANTED
        }
        val isModern = snapshot.sdkInt >= Build.VERSION_CODES.TIRAMISU
        return Row(
            id = RowId.WIFI,
            titleRes = if (isModern) {
                com.techvisiondz.techyshare.R.string.perm_nearby_wifi_title
            } else {
                com.techvisiondz.techyshare.R.string.perm_location_title
            },
            explanationRes = if (isModern) {
                com.techvisiondz.techyshare.R.string.perm_nearby_wifi_explanation
            } else {
                com.techvisiondz.techyshare.R.string.perm_location_explanation
            },
            status = status,
            requestable = status == RowStatus.NOT_GRANTED,
            openSettings = status == RowStatus.PERMANENTLY_DENIED
        )
    }

    private fun bluetoothRow(snapshot: Snapshot): Row {
        val required = PermissionManager.requiredBluetoothRuntimePermissions(snapshot.sdkInt)
        if (required.isEmpty()) {
            // Install-time permissions below Android 12: nothing to request.
            return Row(
                id = RowId.BLUETOOTH,
                titleRes = com.techvisiondz.techyshare.R.string.perm_bluetooth_title,
                explanationRes = com.techvisiondz.techyshare.R.string.perm_bluetooth_explanation,
                status = RowStatus.NOT_REQUIRED,
                requestable = false,
                openSettings = false
            )
        }
        val missing = required.filterNot { it in snapshot.grantedPermissions }
        val denied = required.filter { it in snapshot.permanentlyDeniedPermissions }
        val status = when {
            missing.isEmpty() -> RowStatus.GRANTED
            denied.size == required.size -> RowStatus.PERMANENTLY_DENIED
            else -> RowStatus.NOT_GRANTED
        }
        return Row(
            id = RowId.BLUETOOTH,
            titleRes = com.techvisiondz.techyshare.R.string.perm_bluetooth_title,
            explanationRes = com.techvisiondz.techyshare.R.string.perm_bluetooth_explanation,
            status = status,
            requestable = status == RowStatus.NOT_GRANTED,
            openSettings = status == RowStatus.PERMANENTLY_DENIED
        )
    }

    private fun notificationsRow(snapshot: Snapshot): Row {
        val runtimeRequired =
            snapshot.sdkInt >= Build.VERSION_CODES.TIRAMISU
        val status = when (snapshot.notificationAccess) {
            NotificationAccessStatus.GRANTED -> RowStatus.GRANTED
            NotificationAccessStatus.NOT_REQUIRED -> RowStatus.NOT_REQUIRED
            NotificationAccessStatus.PERMANENTLY_DENIED -> RowStatus.PERMANENTLY_DENIED
            NotificationAccessStatus.NEEDS_PERMISSION,
            NotificationAccessStatus.BLOCKED_IN_SYSTEM -> RowStatus.NOT_GRANTED
        }
        return Row(
            id = RowId.NOTIFICATIONS,
            titleRes = com.techvisiondz.techyshare.R.string.perm_notifications_title,
            explanationRes = com.techvisiondz.techyshare.R.string.perm_notifications_explanation,
            status = status,
            requestable = runtimeRequired &&
                status == RowStatus.NOT_GRANTED &&
                !snapshot.notificationPermissionGranted,
            openSettings = status != RowStatus.GRANTED && status != RowStatus.NOT_REQUIRED
        )
    }

    /** Convenience: the runtime permission strings to request for a row. */
    @SuppressLint("InlinedApi")
    fun requestablePermissions(id: RowId, sdkInt: Int): List<String> = when (id) {
        RowId.WIFI -> PermissionManager.requiredWifiRuntimePermissions(sdkInt)
        RowId.BLUETOOTH -> PermissionManager.requiredBluetoothRuntimePermissions(sdkInt)
        RowId.NOTIFICATIONS -> if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            emptyList()
        }
    }
}
