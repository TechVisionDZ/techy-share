package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.notifications.NotificationAccessEvaluator
import com.techvisiondz.techyshare.notifications.NotificationAccessSnapshot
import com.techvisiondz.techyshare.notifications.NotificationAccessStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests for the Android-version-aware notification access evaluator. */
class NotificationAccessEvaluatorTest {

    private fun snapshot(
        sdkInt: Int,
        permissionGranted: Boolean = false,
        systemEnabled: Boolean = true,
        permanentlyDenied: Boolean = false
    ) = NotificationAccessSnapshot(
        sdkInt = sdkInt,
        permissionGranted = permissionGranted,
        systemNotificationsEnabled = systemEnabled,
        permanentlyDenied = permanentlyDenied
    )

    @Test
    fun `below Android 13 notifications are not required`() {
        assertEquals(
            NotificationAccessStatus.NOT_REQUIRED,
            NotificationAccessEvaluator.evaluate(snapshot(sdkInt = 32))
        )
    }

    @Test
    fun `below Android 13 system toggle off still reports blocked`() {
        assertEquals(
            NotificationAccessStatus.BLOCKED_IN_SYSTEM,
            NotificationAccessEvaluator.evaluate(
                snapshot(sdkInt = 32, systemEnabled = false)
            )
        )
    }

    @Test
    fun `android 13 without permission needs permission`() {
        assertEquals(
            NotificationAccessStatus.NEEDS_PERMISSION,
            NotificationAccessEvaluator.evaluate(snapshot(sdkInt = 33))
        )
    }

    @Test
    fun `android 13 with permission and system enabled is granted`() {
        assertEquals(
            NotificationAccessStatus.GRANTED,
            NotificationAccessEvaluator.evaluate(
                snapshot(sdkInt = 33, permissionGranted = true)
            )
        )
    }

    @Test
    fun `android 13 with permission but system toggle off is blocked`() {
        assertEquals(
            NotificationAccessStatus.BLOCKED_IN_SYSTEM,
            NotificationAccessEvaluator.evaluate(
                snapshot(sdkInt = 34, permissionGranted = true, systemEnabled = false)
            )
        )
    }

    @Test
    fun `permanently denied takes priority`() {
        assertEquals(
            NotificationAccessStatus.PERMANENTLY_DENIED,
            NotificationAccessEvaluator.evaluate(
                snapshot(sdkInt = 33, permanentlyDenied = true)
            )
        )
    }

    @Test
    fun `runtime permission flag is never required below 13`() {
        for (sdk in 26..32) {
            assertFalse(NotificationAccessEvaluator.isRuntimePermissionRequired(sdk))
        }
        for (sdk in 33..36) {
            assertTrue(NotificationAccessEvaluator.isRuntimePermissionRequired(sdk))
        }
    }
}
