package com.techvisiondz.techyshare.presentation.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.techvisiondz.techyshare.permissions.PermissionEnvironment

/**
 * Automatic permission onboarding gate.
 *
 * Evaluates the permissions + environment required for local sharing and, when
 * everything is satisfied, renders [content]. Otherwise it shows an actionable,
 * localized explanation and:
 *
 *  - requests the missing dangerous permissions through the system dialogs
 *    (only those that are actually missing and not permanently denied);
 *  - offers "Open app settings" when a permission was permanently denied;
 *  - offers direct jumps to Wi-Fi / location settings when those system states
 *    block discovery (these are NOT permission problems);
 *  - re-evaluates the state on every ON_RESUME, so returning from Android
 *    Settings refreshes the gate automatically and the original operation
 *    continues without the user having to restart anything.
 */
@Composable
fun PermissionGate(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val activity = remember { context.findActivity() }
    var permanentlyDenied by remember { mutableStateOf(emptySet<String>()) }
    var hasRequestedBefore by remember { mutableStateOf(false) }

    var evaluation by remember {
        mutableStateOf(PermissionEnvironment.probe(context, permanentlyDeniedPermissions = permanentlyDenied))
    }

    val requestLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val denied = result.filterValues { !it }.keys
        if (denied.isNotEmpty() && hasRequestedBefore) {
            // After a repeat denial, "shouldShowRationale == false" means the
            // user chose "Don't ask again" -> only Settings can fix it now.
            val nowPermanent = denied.filter { permission ->
                activity?.shouldShowRequestPermissionRationale(permission) == false
            }
            if (nowPermanent.isNotEmpty()) {
                permanentlyDenied = permanentlyDenied + nowPermanent
            }
        }
        hasRequestedBefore = true
        evaluation = PermissionEnvironment.probe(
            context,
            permanentlyDeniedPermissions = permanentlyDenied
        )
    }

    // Returning from Android Settings (or toggling Wi-Fi in quick settings)
    // always triggers ON_RESUME: refresh so stale state never lingers.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                evaluation = PermissionEnvironment.probe(
                    context,
                    permanentlyDeniedPermissions = permanentlyDenied
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (evaluation.allRequirementsSatisfied) {
        // Wi-Fi Direct is unblocked; opportunistically collect the fallback
        // Bluetooth permissions once (never re-asking after a rationale-denial
        // and never for permanently denied permissions).
        val autoRequestable = evaluation.missingBluetoothPermissions.filter {
            it !in permanentlyDenied &&
                activity?.shouldShowRequestPermissionRationale(it) != true
        }
        var bluetoothAutoRequested by remember { mutableStateOf(false) }
        LaunchedEffect(evaluation) {
            if (!bluetoothAutoRequested && autoRequestable.isNotEmpty()) {
                bluetoothAutoRequested = true
                requestLauncher.launch(autoRequestable.toTypedArray())
            }
        }
        content()
        return
    }

    val missingPermissions = evaluation.missingWifiPermissions + evaluation.missingBluetoothPermissions
    val requestablePermissions = missingPermissions.filterNot { it in permanentlyDenied }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AdminPanelSettings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.permission_gate_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.permission_gate_rationale),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (missingPermissions.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.permission_gate_missing_header),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                missingPermissions.forEach { permission ->
                    Text(
                        text = "•  " + stringResource(reasonFor(permission)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            if (evaluation.isWifiPermanentlyDenied) {
                Text(
                    text = stringResource(R.string.permission_gate_permanently_denied),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { openAppSettings(context) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(text = stringResource(R.string.permission_gate_open_settings))
                }
            } else if (requestablePermissions.isNotEmpty()) {
                Button(
                    onClick = {
                        requestLauncher.launch(requestablePermissions.toTypedArray())
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(text = stringResource(R.string.permission_gate_grant_btn))
                }
            }

            if (evaluation.hasWifiBlock) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.WifiOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.error_wifi_disabled),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { openWifiSettings(context) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(text = stringResource(R.string.permission_open_wifi_btn))
                }
            }

            if (evaluation.hasLocationServicesBlock) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.error_location_disabled),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { openLocationSettings(context) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(text = stringResource(R.string.permission_open_location_btn))
                }
            }

            if (evaluation.hasHardwareBlock) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.error_wifi_unsupported),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun reasonFor(permission: String): Int = when (permission) {
    Manifest.permission.NEARBY_WIFI_DEVICES -> R.string.permission_reason_nearby_wifi
    Manifest.permission.ACCESS_FINE_LOCATION -> R.string.permission_reason_fine_location
    Manifest.permission.ACCESS_COARSE_LOCATION -> R.string.permission_reason_coarse_location
    Manifest.permission.BLUETOOTH_SCAN -> R.string.permission_reason_bluetooth_scan
    Manifest.permission.BLUETOOTH_CONNECT -> R.string.permission_reason_bluetooth_connect
    else -> R.string.permission_reason_generic
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun openWifiSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        Intent(Settings.Panel.ACTION_WIFI)
    } else {
        Intent(Settings.ACTION_WIFI_SETTINGS)
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun openLocationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
