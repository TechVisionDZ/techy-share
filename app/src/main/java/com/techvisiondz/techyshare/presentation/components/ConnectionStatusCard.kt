package com.techvisiondz.techyshare.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.techvisiondz.techyshare.R
import com.techvisiondz.techyshare.domain.model.ConnectionStatus
import com.techvisiondz.techyshare.domain.model.ConnectionType

@Composable
fun ConnectionStatusCard(
    status: ConnectionStatus,
    activeTransport: ConnectionType = ConnectionType.WIFI_DIRECT,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val statusColor = when (status) {
                        is ConnectionStatus.Connected -> MaterialTheme.colorScheme.primary
                        is ConnectionStatus.Connecting, ConnectionStatus.Discovering -> MaterialTheme.colorScheme.tertiary
                        is ConnectionStatus.Error -> MaterialTheme.colorScheme.error
                        ConnectionStatus.Disconnected -> MaterialTheme.colorScheme.outline
                    }
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.connection_status),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row {
                    Icon(
                        imageVector = Icons.Default.Wifi,
                        contentDescription = stringResource(R.string.wifi_direct_desc),
                        tint = if (activeTransport == ConnectionType.WIFI_DIRECT) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Default.Bluetooth,
                        contentDescription = stringResource(R.string.bluetooth_desc),
                        tint = if (activeTransport == ConnectionType.BLUETOOTH) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            val statusText = when (status) {
                is ConnectionStatus.Connected -> {
                    if (status.isGroupOwner) {
                        stringResource(R.string.status_connected_host, status.peer.name)
                    } else {
                        stringResource(R.string.status_connected_to, status.peer.name)
                    }
                }
                is ConnectionStatus.Connecting -> stringResource(R.string.status_connecting_to, status.deviceName)
                is ConnectionStatus.Error -> status.messageRes?.let { stringResource(it) } ?: status.message
                ConnectionStatus.Discovering -> stringResource(R.string.searching_devices)
                ConnectionStatus.Disconnected -> stringResource(R.string.status_idle)
            }

            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (status is ConnectionStatus.Error) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}
