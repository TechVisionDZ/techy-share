package com.techvisiondz.techyshare.presentation.receive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techvisiondz.techyshare.R
import com.techvisiondz.techyshare.core.util.FormatUtils
import com.techvisiondz.techyshare.domain.model.PeerDevice
import com.techvisiondz.techyshare.filetransfer.engine.PendingHandshake
import com.techvisiondz.techyshare.presentation.components.PermissionGate
import com.techvisiondz.techyshare.presentation.components.RadarPulseAnimation

@Composable
fun ReceiveScreen(
    uiState: ReceiveUiState,
    onToggleReceiving: (Boolean) -> Unit,
    onAcceptIncoming: () -> Unit,
    onDeclineIncoming: () -> Unit,
    onConfirmSecurity: (String) -> Unit,
    onDeclineSecurity: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    // Permission onboarding for the receive transport: the visibility toggle,
    // radar and QR/PIN panel are only usable once required permissions and
    // device states are satisfied. Once the gate opens (including after
    // returning from Settings), receiving is (re)started automatically so the
    // user does not have to toggle it manually.
    PermissionGate(modifier = modifier) {
        var restartRequested by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (!restartRequested) {
                restartRequested = true
                if (uiState.isReceivingActive) onToggleReceiving(true)
            }
        }

        ReceiveContent(
            uiState = uiState,
            onToggleReceiving = onToggleReceiving,
            onAcceptIncoming = onAcceptIncoming,
            onDeclineIncoming = onDeclineIncoming,
            onConfirmSecurity = onConfirmSecurity,
            onDeclineSecurity = onDeclineSecurity
        )
    }
}

@Composable
private fun ReceiveContent(
    uiState: ReceiveUiState,
    onToggleReceiving: (Boolean) -> Unit,
    onAcceptIncoming: () -> Unit,
    onDeclineIncoming: () -> Unit,
    onConfirmSecurity: (String) -> Unit,
    onDeclineSecurity: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Active Toggle Header
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.device_visible),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (uiState.isReceivingActive) stringResource(R.string.device_visible_desc) else stringResource(R.string.receiving_mode_off_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = uiState.isReceivingActive,
                    onCheckedChange = onToggleReceiving,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        // Visual Radar Animation
        RadarPulseAnimation(isActive = uiState.isReceivingActive)

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = if (uiState.isReceivingActive) stringResource(R.string.waiting_for_sender) else stringResource(R.string.receiving_mode_off),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.device_label, uiState.deviceName),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Incoming Request Card Prompt (If active)
        if (uiState.incomingRequest != null) {
            IncomingRequestCard(
                peer = uiState.incomingRequest,
                fileName = uiState.incomingFileName,
                fileSize = uiState.incomingFileSize,
                onAccept = onAcceptIncoming,
                onDecline = onDeclineIncoming
            )
            Spacer(modifier = Modifier.height(20.dp))
        }

        // Secure session verification card
        SecurityVerificationCard(
            prompt = uiState.securityPrompt,
            onConfirm = onConfirmSecurity,
            onDecline = onDeclineSecurity
        )
    }
}

@Composable
private fun SecurityVerificationCard(
    prompt: PendingHandshake?,
    onConfirm: (String) -> Unit,
    onDecline: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(12.dp))
            if (prompt != null) {
                Text(
                    text = stringResource(R.string.security_verify_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.security_verify_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = prompt.sasCode,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onDecline(prompt.id) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(text = stringResource(R.string.security_decline_secure))
                    }
                    Button(
                        onClick = { onConfirm(prompt.id) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(text = stringResource(R.string.security_confirm_match))
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.secure_connection_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.secure_connection_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun IncomingRequestCard(
    peer: PeerDevice,
    fileName: String,
    fileSize: Long,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.incoming_transfer_prompt),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.incoming_transfer_from, peer.name, fileName, FormatUtils.formatFileSize(fileSize)),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onDecline,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(text = stringResource(R.string.decline))
                }
                Button(
                    onClick = onAccept,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(text = stringResource(R.string.accept))
                }
            }
        }
    }
}
