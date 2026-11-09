package com.techvisiondz.techyshare.data.connectivity

import com.techvisiondz.techyshare.connectivity.ConnectivityManager
import com.techvisiondz.techyshare.connectivity.model.ConnectivityState
import com.techvisiondz.techyshare.domain.model.ConnectionStatus
import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.model.PeerDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class FakeConnectivityManager : ConnectivityManager {

    private val samplePeers = listOf(
        PeerDevice("1", "Galaxy S24 Ultra", "192.168.49.10", "Phone", ConnectionType.WIFI_DIRECT, 95),
        PeerDevice("2", "Pixel 8 Pro", "192.168.49.12", "Phone", ConnectionType.WIFI_DIRECT, 85),
        PeerDevice("3", "Tab S9 Ultra", "00:11:22:33:44:55", "Tablet", ConnectionType.BLUETOOTH, 60)
    )

    private val _state = MutableStateFlow(
        ConnectivityState(
            status = ConnectionStatus.Disconnected,
            discoveredPeers = emptyList()
        )
    )

    override val state: StateFlow<ConnectivityState> = _state.asStateFlow()

    override suspend fun startDiscovery() {
        _state.update {
            it.copy(
                status = ConnectionStatus.Discovering,
                discoveredPeers = samplePeers
            )
        }
    }

    override suspend fun stopDiscovery() {
        _state.update {
            it.copy(
                status = ConnectionStatus.Disconnected,
                discoveredPeers = emptyList()
            )
        }
    }

    override suspend fun connectToDevice(peer: PeerDevice) {
        _state.update {
            it.copy(
                status = ConnectionStatus.Connected(peer, peer.connectionType)
            )
        }
    }

    override suspend fun disconnect() {
        _state.update {
            it.copy(status = ConnectionStatus.Disconnected)
        }
    }

    override suspend fun startReceivingMode() {
        _state.update {
            it.copy(
                status = ConnectionStatus.Discovering,
                activeTransport = ConnectionType.WIFI_DIRECT
            )
        }
    }

    override suspend fun stopReceivingMode() {
        _state.update {
            it.copy(status = ConnectionStatus.Disconnected)
        }
    }
}
