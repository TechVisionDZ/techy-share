package com.techvisiondz.techyshare.presentation.settings

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.techvisiondz.techyshare.R
import com.techvisiondz.techyshare.notifications.NotificationAccess
import com.techvisiondz.techyshare.permissions.PermissionManager
import com.techvisiondz.techyshare.permissions.PermissionStatusPresenter
import com.techvisiondz.techyshare.permissions.PermissionStatusPresenter.RowId
import com.techvisiondz.techyshare.permissions.PermissionStatusPresenter.RowStatus

/**
 * Permissions overview page. Every row is derived from
 * [PermissionStatusPresenter] (pure, version-aware logic shared with the
 * evaluator), so a permission is never reported as missing when it is not
 * required for the current Android API. Bluetooth gaps never affect Wi-Fi
 * Direct: they are displayed as the fallback transport they are.
 */
@Composable
@SuppressLint("InlinedApi")
fun PermissionsScreen(
    onOpenNotificationSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember { context.findActivity() }
    val sdkInt = Build.VERSION.SDK_INT

    var permanentlyDenied by remember { mutableStateOf(emptySet<String>()) }
    var hasRequestedBefore by remember { mutableStateOf(false) }
    var notificationPermanentDenied by remember { mutableStateOf(false) }
    var notificationRequestedBefore by remember { mutableStateOf(false) }

    fun probeSnapshot(): PermissionStatusPresenter.Snapshot {
        val granted = PermissionManager.grantedPermissions(
            context,
            PermissionManager.allCandidatePermissions()
        )
        val notificationPermissionGranted =
            PermissionManager.hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        val notificationAccess = NotificationAccess.probe(
            context,
            permanentlyDenied = notificationPermanentDenied
        )
        return PermissionStatusPresenter.Snapshot(
            sdkInt = sdkInt,
            grantedPermissions = granted,
            permanentlyDeniedPermissions = permanentlyDenied,
            notificationAccess = notificationAccess,
            notificationPermissionGranted = notificationPermissionGranted
        )
    }

    var snapshot by remember { mutableStateOf(probeSnapshot()) }

    val requestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val denied = result.filterValues { !it }.keys
        if (denied.isNotEmpty() && hasRequestedBefore) {
            val nowPermanent = denied.filter { permission ->
                activity?.shouldShowRequestPermissionRationale(permission) == false
            }
            if (nowPermanent.isNotEmpty()) {
                permanentlyDenied = permanentlyDenied + nowPermanent
            }
        }
        hasRequestedBefore = true
        snapshot = probeSnapshot()
    }

    val notificationRequestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted && notificationRequestedBefore) {
            if (activity?.shouldShowRequestPermissionRationale(
                    Manifest.permission.POST_NOTIFICATIONS
                ) == false
            ) {
                notificationPermanentDenied = true
            }
        }
        notificationRequestedBefore = true
        snapshot = probeSnapshot()
    }

    // Returning from Android Settings refreshes all statuses.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                snapshot = probeSnapshot()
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
        Text(
            text = stringResource(R.string.permissions_page_intro),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)
        )

        val rows = PermissionStatusPresenter.rows(snapshot)
        rows.forEachIndexed { index, row ->
            PermissionRowCard(
                id = row.id,
                titleRes = row.titleRes,
                explanationRes = row.explanationRes,
                status = row.status,
                onRequest = {
                    val permissions = PermissionStatusPresenter
                        .requestablePermissions(row.id, sdkInt)
                        .filterNot { it in permanentlyDenied }
                    if (permissions.isNotEmpty()) {
                        if (row.id == RowId.NOTIFICATIONS) {
                            notificationRequestedBefore = true
                            notificationRequestLauncher.launch(
                                permissions.single()
                            )
                        } else {
                            hasRequestedBefore = true
                            requestLauncher.launch(permissions.toTypedArray())
                        }
                    }
                },
                onOpenSettings = {
                    when (row.id) {
                        RowId.NOTIFICATIONS -> openNotificationSystemSettings(context)
                        else -> openAppSettings(context)
                    }
                },
                onOpenInApp = onOpenNotificationSettings
            )
            if (index != rows.lastIndex) {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AdminPanelSettings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.permissions_page_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun PermissionRowCard(
    id: RowId,
    titleRes: Int,
    explanationRes: Int,
    status: RowStatus,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenInApp: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val icon: ImageVector = when (id) {
                    RowId.WIFI -> Icons.Default.Wifi
                    RowId.BLUETOOTH -> Icons.Default.Bluetooth
                    RowId.NOTIFICATIONS -> Icons.Default.Notifications
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(titleRes),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    StatusChip(status)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = stringResource(explanationRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Action
            Spacer(modifier = Modifier.height(12.dp))
            when {
                id == RowId.NOTIFICATIONS && status == RowStatus.NOT_GRANTED -> {
                    // Route through the dedicated Notifications page, which has
                    // the correct request/settings behavior per Android version.
                    Button(
                        onClick = onOpenInApp,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(text = stringResource(R.string.perm_action_manage_notifications))
                    }
                }
                status == RowStatus.NOT_GRANTED -> Button(
                    onClick = onRequest,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(text = stringResource(R.string.perm_action_request))
                }
                status == RowStatus.PERMANENTLY_DENIED -> OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(text = stringResource(R.string.perm_action_open_settings))
                }
                else -> {}
            }
        }
    }
}

@Composable
private fun StatusChip(status: RowStatus) {
    val (textRes, color, icon) = when (status) {
        RowStatus.GRANTED -> Triple(
            R.string.perm_status_granted,
            MaterialTheme.colorScheme.primary,
            Icons.Default.CheckCircle
        )
        RowStatus.NOT_GRANTED -> Triple(
            R.string.perm_status_not_granted,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Default.RemoveCircle
        )
        RowStatus.PERMANENTLY_DENIED -> Triple(
            R.string.perm_status_permanently_denied,
            MaterialTheme.colorScheme.error,
            Icons.Default.Warning
        )
        RowStatus.NOT_REQUIRED -> Triple(
            R.string.perm_status_not_required,
            MaterialTheme.colorScheme.outline,
            Icons.Default.CheckCircle
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(top = 2.dp)
            .background(
                color.copy(alpha = 0.12f),
                RoundedCornerShape(50)
            )
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = color
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(textRes),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun openNotificationSystemSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
