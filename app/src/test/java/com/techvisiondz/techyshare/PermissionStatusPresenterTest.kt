package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.notifications.NotificationAccessStatus
import com.techvisiondz.techyshare.permissions.PermissionStatusPresenter
import com.techvisiondz.techyshare.permissions.PermissionStatusPresenter.RowId
import com.techvisiondz.techyshare.permissions.PermissionStatusPresenter.RowStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the Permissions page presentation logic: rows must reflect the
 * Android version (never showing install-time/not-required permissions as
 * missing) and Bluetooth gaps must never block the Wi-Fi transport.
 */
class PermissionStatusPresenterTest {

    private val nearbyWifi = "android.permission.NEARBY_WIFI_DEVICES"
    private val fineLocation = "android.permission.ACCESS_FINE_LOCATION"
    private val coarseLocation = "android.permission.ACCESS_COARSE_LOCATION"
    private val btScan = "android.permission.BLUETOOTH_SCAN"
    private val btConnect = "android.permission.BLUETOOTH_CONNECT"

    private fun snapshot(
        sdkInt: Int,
        granted: Set<String>,
        permanentlyDenied: Set<String> = emptySet(),
        notificationAccess: NotificationAccessStatus = NotificationAccessStatus.NOT_REQUIRED,
        notificationPermissionGranted: Boolean = sdkInt < 33
    ) = PermissionStatusPresenter.Snapshot(
        sdkInt = sdkInt,
        grantedPermissions = granted,
        permanentlyDeniedPermissions = permanentlyDenied,
        notificationAccess = notificationAccess,
        notificationPermissionGranted = notificationPermissionGranted
    )

    private fun rowById(id: RowId, rows: List<PermissionStatusPresenter.Row>) =
        rows.first { it.id == id }

    @Test
    fun `android 13 - location is not shown and wifi row uses nearby devices`() {
        val rows = PermissionStatusPresenter.rows(snapshot(33, granted = setOf(nearbyWifi)))
        val wifi = rowById(RowId.WIFI, rows)
        assertEquals(RowId.WIFI, wifi.id)
        // Title must be the Nearby Wi-Fi row (not the legacy location row).
        assertEquals(
            com.techvisiondz.techyshare.R.string.perm_nearby_wifi_title,
            wifi.titleRes
        )
        assertEquals(RowStatus.GRANTED, wifi.status)
    }

    @Test
    fun `android 12 - wifi row requires location permissions`() {
        val rows = PermissionStatusPresenter.rows(
            snapshot(32, granted = setOf(fineLocation, coarseLocation))
        )
        val wifi = rowById(RowId.WIFI, rows)
        assertEquals(
            com.techvisiondz.techyshare.R.string.perm_location_title,
            wifi.titleRes
        )
        assertEquals(RowStatus.GRANTED, wifi.status)
    }

    @Test
    fun `android 13 - missing nearby wifi is not granted and requestable`() {
        val rows = PermissionStatusPresenter.rows(snapshot(33, granted = emptySet()))
        val wifi = rowById(RowId.WIFI, rows)
        assertEquals(RowStatus.NOT_GRANTED, wifi.status)
        assertTrue(wifi.requestable)
        assertFalse(wifi.openSettings)
    }

    @Test
    fun `android 13 - permanently denied wifi offers open settings only`() {
        val rows = PermissionStatusPresenter.rows(
            snapshot(33, granted = emptySet(), permanentlyDenied = setOf(nearbyWifi))
        )
        val wifi = rowById(RowId.WIFI, rows)
        assertEquals(RowStatus.PERMANENTLY_DENIED, wifi.status)
        assertFalse(wifi.requestable)
        assertTrue(wifi.openSettings)
    }

    @Test
    fun `bluetooth below android 12 is never required`() {
        val rows = PermissionStatusPresenter.rows(snapshot(29, granted = emptySet()))
        val bluetooth = rowById(RowId.BLUETOOTH, rows)
        assertEquals(RowStatus.NOT_REQUIRED, bluetooth.status)
        assertFalse(bluetooth.requestable)
        assertFalse(bluetooth.openSettings)
    }

    @Test
    fun `bluetooth on android 12+ missing is not granted`() {
        val rows = PermissionStatusPresenter.rows(snapshot(31, granted = emptySet()))
        val bluetooth = rowById(RowId.BLUETOOTH, rows)
        assertEquals(RowStatus.NOT_GRANTED, bluetooth.status)
        assertTrue(bluetooth.requestable)
    }

    @Test
    fun `bluetooth permanently denied never blocks wifi row`() {
        // All Bluetooth permissions denied, Wi-Fi fully granted: the Wi-Fi row
        // stays GRANTED (transports are handled separately).
        val rows = PermissionStatusPresenter.rows(
            snapshot(
                33,
                granted = setOf(nearbyWifi),
                permanentlyDenied = setOf(btScan, btConnect)
            )
        )
        assertEquals(RowStatus.GRANTED, rowById(RowId.WIFI, rows).status)
        assertEquals(
            RowStatus.PERMANENTLY_DENIED,
            rowById(RowId.BLUETOOTH, rows).status
        )
    }

    @Test
    fun `notifications below android 13 are not required`() {
        val rows = PermissionStatusPresenter.rows(
            snapshot(32, granted = emptySet())
        )
        val notifications = rowById(RowId.NOTIFICATIONS, rows)
        assertEquals(RowStatus.NOT_REQUIRED, notifications.status)
        assertFalse(notifications.requestable)
    }

    @Test
    fun `notifications on android 13 without permission are not granted`() {
        val rows = PermissionStatusPresenter.rows(
            snapshot(
                33,
                granted = setOf(nearbyWifi),
                notificationAccess = NotificationAccessStatus.NEEDS_PERMISSION
            )
        )
        val notifications = rowById(RowId.NOTIFICATIONS, rows)
        assertEquals(RowStatus.NOT_GRANTED, notifications.status)
        assertTrue(notifications.requestable)
    }

    @Test
    fun `notifications permanently denied maps and is not requestable`() {
        val rows = PermissionStatusPresenter.rows(
            snapshot(
                34,
                granted = setOf(nearbyWifi),
                notificationAccess = NotificationAccessStatus.PERMANENTLY_DENIED
            )
        )
        val notifications = rowById(RowId.NOTIFICATIONS, rows)
        assertEquals(RowStatus.PERMANENTLY_DENIED, notifications.status)
        assertFalse(notifications.requestable)
        assertTrue(notifications.openSettings)
    }

    @Test
    fun `system blocked notifications route to settings, not a permission request`() {
        val rows = PermissionStatusPresenter.rows(
            snapshot(
                33,
                granted = setOf(nearbyWifi),
                notificationAccess = NotificationAccessStatus.BLOCKED_IN_SYSTEM,
                notificationPermissionGranted = true
            )
        )
        val notifications = rowById(RowId.NOTIFICATIONS, rows)
        assertEquals(RowStatus.NOT_GRANTED, notifications.status)
        assertFalse(notifications.requestable)
        assertTrue(notifications.openSettings)
    }

    @Test
    fun `system blocked and permission still missing is requestable`() {
        val rows = PermissionStatusPresenter.rows(
            snapshot(
                33,
                granted = setOf(nearbyWifi),
                notificationAccess = NotificationAccessStatus.BLOCKED_IN_SYSTEM,
                notificationPermissionGranted = false
            )
        )
        val notifications = rowById(RowId.NOTIFICATIONS, rows)
        assertEquals(RowStatus.NOT_GRANTED, notifications.status)
        assertTrue(notifications.requestable)
    }

    @Test
    fun `requestable permission strings match the api level`() {
        assertEquals(
            listOf(nearbyWifi),
            PermissionStatusPresenter.requestablePermissions(RowId.WIFI, 33)
        )
        assertEquals(
            listOf(fineLocation, coarseLocation),
            PermissionStatusPresenter.requestablePermissions(RowId.WIFI, 30)
        )
        assertEquals(
            listOf(btScan, btConnect),
            PermissionStatusPresenter.requestablePermissions(RowId.BLUETOOTH, 34)
        )
        assertTrue(
            PermissionStatusPresenter.requestablePermissions(RowId.BLUETOOTH, 29).isEmpty()
        )
    }
}
