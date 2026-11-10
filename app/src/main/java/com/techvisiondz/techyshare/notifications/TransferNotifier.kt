package com.techvisiondz.techyshare.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.techvisiondz.techyshare.MainActivity
import com.techvisiondz.techyshare.R
import com.techvisiondz.techyshare.domain.model.TransferStatus
import com.techvisiondz.techyshare.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.first

/**
 * Posts purely local transfer-status notifications (completed / failed /
 * cancelled). No push, no cloud, no backend: every notification is created on
 * the device itself when a transfer session reaches a terminal state.
 *
 * A notification is shown only when ALL of the following hold:
 *  - the in-app notification preference is enabled (persisted in Settings);
 *  - the system allows notifications for the app;
 *  - on Android 13+, the POST_NOTIFICATIONS runtime permission is granted.
 */
class TransferNotifier(
    private val context: Context,
    private val settingsRepository: SettingsRepository
) {

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notif_channel_description)
        }
        context.getSystemService(NotificationManager::class.java)
            ?.createNotificationChannel(channel)
    }

    /** Safe to call from any thread/coroutine; never throws. */
    suspend fun notifyTransferResult(
        isIncoming: Boolean,
        status: TransferStatus,
        fileName: String
    ) {
        try {
            val preferenceEnabled = runCatching {
                settingsRepository.getSettings().first().notificationsEnabled
            }.getOrDefault(true)
            if (!preferenceEnabled) return

            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }

            ensureChannel()

            val directionText = context.getString(
                if (isIncoming) R.string.notif_direction_incoming
                else R.string.notif_direction_outgoing
            )
            val (titleRes, fallback) = when (status) {
                TransferStatus.COMPLETED ->
                    R.string.notif_transfer_completed to "Transfer completed"
                TransferStatus.CANCELLED ->
                    R.string.notif_transfer_cancelled to "Transfer cancelled"
                else ->
                    R.string.notif_transfer_failed to "Transfer failed"
            }

            val openApp = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).setFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_transfer)
                .setContentTitle(context.getString(titleRes))
                .setContentText("$directionText · $fileName")
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText("$directionText · $fileName")
                )
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()

            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED ||
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
            ) {
                runCatching { manager.notify(fileName.hashCode(), notification) }
            }
        } catch (_: SecurityException) {
            // Notification permission revoked between check and post: ignore.
        } catch (_: Exception) {
            // Notifications must never break a transfer.
        }
    }

    private companion object {
        const val CHANNEL_ID = "transfer_status"
    }
}
