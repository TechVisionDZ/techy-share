package com.techvisiondz.techyshare.connectivity.model

import com.techvisiondz.techyshare.domain.model.ConnectionStatus
import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.model.PeerDevice

data class ConnectivityState(
    val status: ConnectionStatus = ConnectionStatus.Disconnected,
    val activeTransport: ConnectionType = ConnectionType.WIFI_DIRECT,
    val isWifiDirectAvailable: Boolean = true,
    val isBluetoothAvailable: Boolean = true,
    val discoveredPeers: List<PeerDevice> = emptyList()
)
