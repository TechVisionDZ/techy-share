package com.techvisiondz.techyshare.presentation.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.techvisiondz.techyshare.R
import com.techvisiondz.techyshare.notifications.NotificationAccess
import com.techvisiondz.techyshare.notifications.NotificationAccessStatus
import com.techvisiondz.techyshare.settings.AppSettings

/**
 * Notifications settings page: in-app master preference, live permission
 * status, request/open-settings actions. Android 13+ uses the
 * POST_NOTIFICATIONS runtime permission; below Android 13 there is no runtime
 * request — only the system-level notification toggle applies.
 */
@Composable
fun NotificationsScreen(
    settings: AppSettings,
    onUpdateNotificationsEnabled: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember { context.findActivity() }
    var permanentlyDenied by remember { mutableStateOf(false) }
    var hasRequestedBefore by remember { mutableStateOf(false) }

    var accessStatus by remember {
        mutableStateOf(NotificationAccess.probe(context))
    }

    val requestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted && hasRequestedBefore) {
            // "shouldShowRationale == false" after a repeat denial means the
            // user chose "Don't ask again".
            if (activity?.shouldShowRequestPermissionRationale(
                    Manifest.permission.POST_NOTIFICATIONS
                ) == false
            ) {
                permanentlyDenied = true
            }
        }
        hasRequestedBefore = true
        accessStatus = NotificationAccess.probe(
            context,
            permanentlyDenied = permanentlyDenied
        )
    }

    // Refresh when returning from the system notification settings.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessStatus = NotificationAccess.probe(
                    context,
                    permanentlyDenied = permanentlyDenied
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Master preference
        SettingsCardContainer {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.notif_enable_title),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.notif_enable_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.notificationsEnabled,
                    onCheckedChange = onUpdateNotificationsEnabled
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Current permission status
        SettingsCardContainer {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val statusIcon = when (accessStatus) {
                        NotificationAccessStatus.GRANTED,
                        NotificationAccessStatus.NOT_REQUIRED -> Icons.Default.NotificationsActive
                        NotificationAccessStatus.NEEDS_PERMISSION,
                        NotificationAccessStatus.PERMANENTLY_DENIED,
                        NotificationAccessStatus.BLOCKED_IN_SYSTEM -> Icons.Default.NotificationsOff
                    }
                    val statusColor = when (accessStatus) {
                        NotificationAccessStatus.GRANTED,
                        NotificationAccessStatus.NOT_REQUIRED -> MaterialTheme.colorScheme.primary
                        NotificationAccessStatus.NEEDS_PERMISSION ->
                            MaterialTheme.colorScheme.onSurfaceVariant
                        NotificationAccessStatus.PERMANENTLY_DENIED,
                        NotificationAccessStatus.BLOCKED_IN_SYSTEM ->
                            MaterialTheme.colorScheme.error
                    }
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusColor
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.notif_status_header),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = when (accessStatus) {
                        NotificationAccessStatus.GRANTED ->
                            stringResource(R.string.notif_status_granted)
                        NotificationAccessStatus.NEEDS_PERMISSION ->
                            stringResource(R.string.notif_status_needs_permission)
                        NotificationAccessStatus.PERMANENTLY_DENIED ->
                            stringResource(R.string.notif_status_permanently_denied)
                        NotificationAccessStatus.BLOCKED_IN_SYSTEM ->
                            stringResource(R.string.notif_status_blocked)
                        NotificationAccessStatus.NOT_REQUIRED ->
                            stringResource(R.string.notif_status_not_required)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (accessStatus == NotificationAccessStatus.PERMANENTLY_DENIED ||
                        accessStatus == NotificationAccessStatus.BLOCKED_IN_SYSTEM
                    ) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )

                Text(
                    text = stringResource(R.string.notif_behavior_explanation),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )

                val runtimeRequired =
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                Spacer(modifier = Modifier.height(12.dp))
                if (runtimeRequired &&
                    accessStatus == NotificationAccessStatus.NEEDS_PERMISSION
                ) {
                    Button(
                        onClick = { requestLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(text = stringResource(R.string.notif_request_permission_btn))
                    }
                }
                if (accessStatus == NotificationAccessStatus.PERMANENTLY_DENIED ||
                    accessStatus == NotificationAccessStatus.BLOCKED_IN_SYSTEM
                ) {
                    Button(
                        onClick = { openSystemNotificationSettings(context) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(text = stringResource(R.string.notif_open_system_settings_btn))
                    }
                }
            }
        }

        // What you get
        Spacer(modifier = Modifier.height(16.dp))
        SettingsCardContainer {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Notifications,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.notif_what_you_get),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun openSystemNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

@Composable
private fun SettingsCardContainer(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        content()
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
