package com.techvisiondz.techyshare.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * How notifications may be shown right now.
 *
 * [NOT_REQUIRED] means the platform does not gate notifications behind a
 * runtime permission (Android 12 and below) and notifications are currently
 * allowed: no action is needed.
 */
enum class NotificationAccessStatus {
    /** Permission granted and system notifications enabled. */
    GRANTED,

    /** Android 13+ runtime permission exists but was not granted yet. */
    NEEDS_PERMISSION,

    /** Android 13+ permission was permanently denied ("Don't ask again"). */
    PERMANENTLY_DENIED,

    /**
     * Notification permission is fine (or not applicable below Android 13),
     * but the user disabled notifications for the app in system settings.
     */
    BLOCKED_IN_SYSTEM,

    /** Below Android 13: no runtime permission needed and notifications work. */
    NOT_REQUIRED
}

/** Plain data snapshot, unit testable without an Android device. */
data class NotificationAccessSnapshot(
    val sdkInt: Int,
    /** Android 13+ POST_NOTIFICATIONS runtime permission state. */
    val permissionGranted: Boolean,
    /** NotificationManagerCompat.areNotificationsEnabled() result. */
    val systemNotificationsEnabled: Boolean,
    /** True when the user previously picked "Don't ask again" for the permission. */
    val permanentlyDenied: Boolean = false
)

object NotificationAccessEvaluator {

    /** POST_NOTIFICATIONS is a runtime permission only on Android 13+. */
    fun isRuntimePermissionRequired(sdkInt: Int): Boolean = sdkInt >= Build.VERSION_CODES.TIRAMISU

    fun evaluate(snapshot: NotificationAccessSnapshot): NotificationAccessStatus {
        val runtimeRequired = isRuntimePermissionRequired(snapshot.sdkInt)
        return when {
            runtimeRequired && !snapshot.permissionGranted && snapshot.permanentlyDenied ->
                NotificationAccessStatus.PERMANENTLY_DENIED
            runtimeRequired && !snapshot.permissionGranted ->
                NotificationAccessStatus.NEEDS_PERMISSION
            !snapshot.systemNotificationsEnabled ->
                NotificationAccessStatus.BLOCKED_IN_SYSTEM
            runtimeRequired -> NotificationAccessStatus.GRANTED
            else -> NotificationAccessStatus.NOT_REQUIRED
        }
    }
}

/** Reads the real device notification state. All probes are defensive. */
object NotificationAccess {

    @SuppressLint("InlinedApi")
    fun probe(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
        permanentlyDenied: Boolean = false
    ): NotificationAccessStatus {
        val permissionGranted = if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else {
            true // no runtime permission below Android 13
        }
        val systemEnabled = runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(true)
        return NotificationAccessEvaluator.evaluate(
            NotificationAccessSnapshot(
                sdkInt = sdkInt,
                permissionGranted = permissionGranted,
                systemNotificationsEnabled = systemEnabled,
                permanentlyDenied = permanentlyDenied
            )
        )
    }
}
