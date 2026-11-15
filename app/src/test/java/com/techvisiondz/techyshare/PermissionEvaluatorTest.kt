package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.permissions.PermissionBlock
import com.techvisiondz.techyshare.permissions.PermissionEnvironmentSnapshot
import com.techvisiondz.techyshare.permissions.PermissionEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the version-aware permission evaluation logic.
 *
 * These cover the root cause of the historical "Wi-Fi permissions not granted"
 * false positive: on Android 13+ (API 33) ACCESS_FINE_LOCATION is NOT required
 * (the manifest caps it at maxSdkVersion="32"), only NEARBY_WIFI_DEVICES.
 */
class PermissionEvaluatorTest {

    private val nearbyWifi = "android.permission.NEARBY_WIFI_DEVICES"
    private val fineLocation = "android.permission.ACCESS_FINE_LOCATION"
    private val coarseLocation = "android.permission.ACCESS_COARSE_LOCATION"
    private val btScan = "android.permission.BLUETOOTH_SCAN"
    private val btConnect = "android.permission.BLUETOOTH_CONNECT"

    private fun snapshot(
        sdkInt: Int,
        granted: Set<String>,
        wifiEnabled: Boolean = true,
        locationServicesEnabled: Boolean = true,
        wifiDirectSupported: Boolean = true,
        bluetoothSupported: Boolean = true,
        bluetoothEnabled: Boolean = true,
        permanentlyDenied: Set<String> = emptySet()
    ) = PermissionEnvironmentSnapshot(
        sdkInt = sdkInt,
        grantedPermissions = granted,
        wifiEnabled = wifiEnabled,
        locationServicesEnabled = locationServicesEnabled,
        wifiDirectSupported = wifiDirectSupported,
        bluetoothSupported = bluetoothSupported,
        bluetoothEnabled = bluetoothEnabled,
        permanentlyDeniedPermissions = permanentlyDenied
    )

    // -- Android 13+ (API 33+) ------------------------------------------------

    @Test
    fun `android 13 - nearby wifi devices alone is sufficient`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 33, granted = setOf(nearbyWifi))
        )
        assertTrue(result.allRequirementsSatisfied)
        assertNull(result.primaryBlock)
    }

    @Test
    fun `android 13 - fine location alone must NOT satisfy wifi requirements`() {
        // Regression test for the original bug: the old evaluator required
        // ACCESS_FINE_LOCATION on API 33+, but the manifest strips it at
        // maxSdkVersion=32, so the check could never pass.
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 33, granted = setOf(fineLocation))
        )
        assertFalse(result.allRequirementsSatisfied)
        assertEquals(listOf(nearbyWifi), result.missingWifiPermissions)
    }

    @Test
    fun `android 13 - location services still required for p2p discovery`() {
        // NEARBY_WIFI_DEVICES replaces the location *permission* on API 33+,
        // but discoverPeers()/requestPeers() still require Location Mode to
        // be enabled on every API level. Regression test for the real-device
        // "No available devices" failure on Android 16/17.
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 33, granted = setOf(nearbyWifi), locationServicesEnabled = false)
        )
        assertFalse(result.allRequirementsSatisfied)
        assertEquals(PermissionBlock.LOCATION_SERVICES_DISABLED, result.primaryBlock)
    }

    @Test
    fun `android 16 - location services disabled blocks discovery`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 36, granted = setOf(nearbyWifi), locationServicesEnabled = false)
        )
        assertFalse(result.allRequirementsSatisfied)
        assertEquals(PermissionBlock.LOCATION_SERVICES_DISABLED, result.primaryBlock)
    }

    @Test
    fun `android 13 - missing nearby wifi permission is reported`() {
        val result = PermissionEvaluator.evaluate(snapshot(sdkInt = 34, granted = emptySet()))
        assertEquals(listOf(nearbyWifi), result.missingWifiPermissions)
        assertEquals(PermissionBlock.MISSING_RUNTIME_PERMISSIONS, result.primaryBlock)
    }

    @Test
    fun `android 16 - nearby wifi devices alone is sufficient`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 36, granted = setOf(nearbyWifi))
        )
        assertTrue(result.allRequirementsSatisfied)
    }

    // -- Android 12 and below (API 26-32) -------------------------------------

    @Test
    fun `android 12 - fine location is required for discovery`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 31, granted = setOf(coarseLocation))
        )
        assertFalse(result.allRequirementsSatisfied)
        assertTrue(fineLocation in result.missingWifiPermissions)
    }

    @Test
    fun `android 12 - fine and coarse location granted satisfies wifi`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 31, granted = setOf(fineLocation, coarseLocation))
        )
        assertTrue(result.missingWifiPermissions.isEmpty())
    }

    @Test
    fun `android 12 - location services disabled blocks discovery`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 32, granted = setOf(fineLocation, coarseLocation), locationServicesEnabled = false)
        )
        assertFalse(result.allRequirementsSatisfied)
        assertEquals(PermissionBlock.LOCATION_SERVICES_DISABLED, result.primaryBlock)
    }

    @Test
    fun `android 8 - same location requirements as android 12`() {
        val result = PermissionEvaluator.evaluate(snapshot(sdkInt = 26, granted = emptySet()))
        assertEquals(setOf(fineLocation, coarseLocation), result.missingWifiPermissions.toSet())
    }

    // -- Bluetooth ------------------------------------------------------------

    @Test
    fun `android 12 - bluetooth scan and connect are runtime requirements`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 31, granted = setOf(nearbyWifi))
        )
        assertEquals(setOf(btScan, btConnect), result.missingBluetoothPermissions.toSet())
    }

    @Test
    fun `below android 12 - bluetooth needs no runtime permissions`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 30, granted = setOf(fineLocation, coarseLocation))
        )
        assertTrue(result.missingBluetoothPermissions.isEmpty())
    }

    @Test
    fun `below android 12 - fine location also covers bluetooth discovery`() {
        // On API <= 30 BLUETOOTH/BLUETOOTH_ADMIN are install-time; only the
        // shared location permission is a runtime requirement.
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 29, granted = setOf(fineLocation, coarseLocation))
        )
        assertTrue(result.allRequirementsSatisfied)
    }

    // -- Environment states (not permission problems) --------------------------

    @Test
    fun `wifi disabled is not reported as a permission problem`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 33, granted = setOf(nearbyWifi), wifiEnabled = false)
        )
        assertFalse(result.allRequirementsSatisfied)
        assertTrue(result.missingWifiPermissions.isEmpty())
        assertEquals(PermissionBlock.WIFI_DISABLED, result.primaryBlock)
        assertTrue(result.hasWifiBlock)
    }

    @Test
    fun `unsupported wifi direct hardware is reported as hardware block`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 33, granted = setOf(nearbyWifi), wifiDirectSupported = false)
        )
        assertFalse(result.allRequirementsSatisfied)
        assertEquals(PermissionBlock.HARDWARE_UNSUPPORTED, result.primaryBlock)
    }

    @Test
    fun `permanently denied permission takes priority over new request`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(
                sdkInt = 33,
                granted = emptySet(),
                permanentlyDenied = setOf(nearbyWifi)
            )
        )
        assertFalse(result.allRequirementsSatisfied)
        assertEquals(PermissionBlock.PERMANENTLY_DENIED, result.primaryBlock)
        assertEquals(listOf(nearbyWifi), result.permanentlyDeniedWifiPermissions)
    }

    @Test
    fun `permanently denied bluetooth permission does not block wifi discovery`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(
                sdkInt = 33,
                granted = setOf(nearbyWifi),
                permanentlyDenied = setOf(btScan, btConnect)
            )
        )
        assertTrue(result.allRequirementsSatisfied)
        assertTrue(result.permanentlyDeniedWifiPermissions.isEmpty())
        assertEquals(setOf(btScan, btConnect), result.permanentlyDeniedBluetoothPermissions.toSet())
    }

    @Test
    fun `permanently denied unknown permission is filtered out`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(
                sdkInt = 33,
                granted = setOf(nearbyWifi),
                permanentlyDenied = setOf("android.permission.CAMERA")
            )
        )
        assertTrue(result.allRequirementsSatisfied)
        assertTrue(result.permanentlyDeniedWifiPermissions.isEmpty())
        assertTrue(result.permanentlyDeniedBluetoothPermissions.isEmpty())
    }

    // -- Combinations -----------------------------------------------------------

    @Test
    fun `multiple missing permissions are all reported`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 31, granted = emptySet())
        )
        assertEquals(
            setOf(fineLocation, coarseLocation, btScan, btConnect),
            (result.missingWifiPermissions + result.missingBluetoothPermissions).toSet()
        )
    }

    @Test
    fun `fully granted environment on android 12 is satisfied`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(
                sdkInt = 32,
                granted = setOf(fineLocation, coarseLocation, btScan, btConnect)
            )
        )
        assertTrue(result.allRequirementsSatisfied)
        assertNull(result.primaryBlock)
    }

    @Test
    fun `hardware block is evaluated before permission block`() {
        val result = PermissionEvaluator.evaluate(
            snapshot(sdkInt = 33, granted = emptySet(), wifiDirectSupported = false)
        )
        assertEquals(PermissionBlock.HARDWARE_UNSUPPORTED, result.primaryBlock)
    }

    @Test
    fun `bluetooth disabled alone does not block evaluation`() {
        // Bluetooth is the fallback transport; a disabled adapter must not
        // block Wi-Fi Direct discovery.
        val result = PermissionEvaluator.evaluate(
            snapshot(
                sdkInt = 33,
                granted = setOf(nearbyWifi, btScan, btConnect),
                bluetoothEnabled = false
            )
        )
        assertTrue(result.allRequirementsSatisfied)
    }
}
