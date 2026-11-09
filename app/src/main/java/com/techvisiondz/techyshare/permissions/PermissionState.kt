package com.techvisiondz.techyshare.permissions

data class PermissionState(
    val hasWifiPermissions: Boolean = false,
    val hasBluetoothPermissions: Boolean = false,
    val hasStoragePermissions: Boolean = false
) {
    val allRequiredGranted: Boolean
        get() = hasWifiPermissions && hasBluetoothPermissions
}
