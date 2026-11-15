package com.techvisiondz.techyshare.permissions

/**
 * All environment facts needed to decide whether a transport can operate.
 * Kept as plain data so [PermissionEvaluator] is fully unit testable.
 */
data class PermissionEnvironmentSnapshot(
    val sdkInt: Int,
    val grantedPermissions: Set<String>,
    val wifiEnabled: Boolean,
    val locationServicesEnabled: Boolean,
    val wifiDirectSupported: Boolean,
    val bluetoothSupported: Boolean,
    val bluetoothEnabled: Boolean,
    /** Permissions the user has permanently denied (e.g. "Don't ask again"). */
    val permanentlyDeniedPermissions: Set<String> = emptySet()
)

/** The single most important thing blocking a transport right now. */
enum class PermissionBlock {
    MISSING_RUNTIME_PERMISSIONS,
    PERMANENTLY_DENIED,
    WIFI_DISABLED,
    LOCATION_SERVICES_DISABLED,
    HARDWARE_UNSUPPORTED
}

/**
 * Full permission + environment evaluation for local sharing.
 *
 * Deliberately distinguishes permission problems (what the app may request or
 * direct the user to Settings for) from device/hardware states (Wi-Fi off,
 * location services off, no Wi-Fi Direct hardware), which are NOT permission
 * problems and must be reported as such.
 */
data class PermissionEvaluation(
    val sdkInt: Int,
    val missingWifiPermissions: List<String>,
    val missingBluetoothPermissions: List<String>,
    /** Wi-Fi transport permissions the user permanently denied. */
    val permanentlyDeniedWifiPermissions: List<String>,
    /** Bluetooth transport permissions the user permanently denied. */
    val permanentlyDeniedBluetoothPermissions: List<String>,
    val wifiEnabled: Boolean,
    val locationServicesEnabled: Boolean,
    val wifiDirectSupported: Boolean,
    val bluetoothSupported: Boolean,
    val bluetoothEnabled: Boolean
) {
    val hasMissingWifiPermissions: Boolean
        get() = missingWifiPermissions.isNotEmpty()

    /**
     * Bluetooth is the fallback transport: its permission gaps are reported
     * (and requested opportunistically) but must never block Wi-Fi Direct
     * discovery. The two transports are handled separately.
     */
    val hasMissingBluetoothPermissions: Boolean
        get() = missingBluetoothPermissions.isNotEmpty()

    val isWifiPermanentlyDenied: Boolean
        get() = permanentlyDeniedWifiPermissions.isNotEmpty()

    /**
     * WifiP2pManager.discoverPeers(), discoverServices() and requestPeers()
     * require Location Mode to be enabled on EVERY supported API level —
     * NEARBY_WIFI_DEVICES (API 33+) replaces the location *permission*, not
     * the location *mode* requirement. Without it peer discovery silently
     * returns no results.
     */
    val requiresLocationServices: Boolean
        get() = true

    val hasLocationServicesBlock: Boolean
        get() = requiresLocationServices && !locationServicesEnabled

    val hasWifiBlock: Boolean
        get() = !wifiEnabled

    val hasHardwareBlock: Boolean
        get() = !wifiDirectSupported

    /** True only when nothing blocks Wi-Fi Direct discovery anymore. */
    val allRequirementsSatisfied: Boolean
        get() = !hasMissingWifiPermissions &&
            !isWifiPermanentlyDenied &&
            !hasWifiBlock &&
            !hasLocationServicesBlock &&
            !hasHardwareBlock

    /** The blocking reason to surface first, or null when everything is fine. */
    val primaryBlock: PermissionBlock?
        get() = when {
            hasHardwareBlock -> PermissionBlock.HARDWARE_UNSUPPORTED
            isWifiPermanentlyDenied -> PermissionBlock.PERMANENTLY_DENIED
            hasMissingWifiPermissions -> PermissionBlock.MISSING_RUNTIME_PERMISSIONS
            hasWifiBlock -> PermissionBlock.WIFI_DISABLED
            hasLocationServicesBlock -> PermissionBlock.LOCATION_SERVICES_DISABLED
            else -> null
        }
}

/** Pure, side-effect-free permission state machine. */
object PermissionEvaluator {

    fun evaluate(snapshot: PermissionEnvironmentSnapshot): PermissionEvaluation {
        val wifiPermissions = PermissionManager.requiredWifiRuntimePermissions(snapshot.sdkInt)
        val bluetoothPermissions = PermissionManager.requiredBluetoothRuntimePermissions(snapshot.sdkInt)
        return PermissionEvaluation(
            sdkInt = snapshot.sdkInt,
            missingWifiPermissions = PermissionManager.missingWifiPermissions(
                snapshot.sdkInt,
                snapshot.grantedPermissions
            ),
            missingBluetoothPermissions = PermissionManager.missingBluetoothPermissions(
                snapshot.sdkInt,
                snapshot.grantedPermissions
            ),
            permanentlyDeniedWifiPermissions = snapshot.permanentlyDeniedPermissions
                .filter { it in wifiPermissions },
            permanentlyDeniedBluetoothPermissions = snapshot.permanentlyDeniedPermissions
                .filter { it in bluetoothPermissions },
            wifiEnabled = snapshot.wifiEnabled,
            locationServicesEnabled = snapshot.locationServicesEnabled,
            wifiDirectSupported = snapshot.wifiDirectSupported,
            bluetoothSupported = snapshot.bluetoothSupported,
            bluetoothEnabled = snapshot.bluetoothEnabled
        )
    }
}
