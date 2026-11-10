package com.techvisiondz.techyshare.presentation.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techvisiondz.techyshare.R
import com.techvisiondz.techyshare.domain.model.ConnectionStatus
import com.techvisiondz.techyshare.domain.model.PeerDevice
import com.techvisiondz.techyshare.presentation.components.NearbyDeviceCard
import com.techvisiondz.techyshare.presentation.components.PermissionGate
import com.techvisiondz.techyshare.presentation.components.RadarPulseAnimation

@Composable
fun DevicesScreen(
    uiState: DevicesUiState,
    onStartScan: () -> Unit,
    onSelectPeer: (PeerDevice) -> Unit,
    onConnectToSelected: () -> Unit,
    onStartTransfer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isScanning = uiState.connectivityState.status is ConnectionStatus.Discovering
    val errorStatus = uiState.connectivityState.status as? ConnectionStatus.Error
    val peers = uiState.connectivityState.discoveredPeers

    // Permission onboarding: the device list (and the automatic first scan)
    // only appears once the runtime permissions and device states required
    // for discovery are satisfied. Returning from Settings refreshes the
    // gate automatically, and the original scan continues right away.
    PermissionGate(modifier = modifier) {
        var autoScanRequested by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (!autoScanRequested) {
                autoScanRequested = true
                onStartScan()
            }
        }

        DevicesContent(
            isScanning = isScanning,
            errorStatus = errorStatus,
            peers = peers,
            uiState = uiState,
            onStartScan = onStartScan,
            onSelectPeer = onSelectPeer,
            onConnectToSelected = onConnectToSelected,
            onStartTransfer = onStartTransfer
        )
    }
}

@Composable
private fun DevicesContent(
    isScanning: Boolean,
    errorStatus: ConnectionStatus.Error?,
    peers: List<PeerDevice>,
    uiState: DevicesUiState,
    onStartScan: () -> Unit,
    onSelectPeer: (PeerDevice) -> Unit,
    onConnectToSelected: () -> Unit,
    onStartTransfer: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Radar Pulse Header
        RadarPulseAnimation(isActive = isScanning)

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = if (isScanning) stringResource(R.string.searching_devices) else stringResource(R.string.devices_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.searching_devices_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(20.dp))

        // Error Card Banner (if error occurred)
        if (errorStatus != null) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Error,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = errorStatus.messageRes?.let { stringResource(it) }
                            ?: errorStatus.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Discovered Devices Header & Scan Action
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.available_devices, peers.size),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            OutlinedButton(
                onClick = onStartScan,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(text = stringResource(R.string.btn_scan_again))
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Peer Device List or Empty State
        if (peers.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Devices,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.outline
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.no_devices_found),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.no_devices_found_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f)
            ) {
                items(peers, key = { it.id }) { peer ->
                    val isSelected = uiState.selectedPeer?.id == peer.id
                    NearbyDeviceCard(
                        device = peer,
                        isSelected = isSelected,
                        isConnecting = uiState.isConnecting && isSelected,
                        onSelect = { onSelectPeer(peer) },
                        onConnect = {
                            onSelectPeer(peer)
                            onConnectToSelected()
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Start Transfer Action
        Button(
            onClick = onStartTransfer,
            enabled = uiState.selectedPeer != null || uiState.isConnected,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = stringResource(R.string.start_transfer_btn),
                modifier = Modifier.padding(vertical = 6.dp),
                fontWeight = FontWeight.Bold
            )
        }
    }
}
