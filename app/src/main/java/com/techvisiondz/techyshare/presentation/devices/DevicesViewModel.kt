package com.techvisiondz.techyshare.presentation.devices

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techvisiondz.techyshare.connectivity.ConnectivityManager
import com.techvisiondz.techyshare.connectivity.model.ConnectivityState
import com.techvisiondz.techyshare.domain.model.ConnectionStatus
import com.techvisiondz.techyshare.domain.model.PeerDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DevicesUiState(
    val connectivityState: ConnectivityState = ConnectivityState(),
    val selectedPeer: PeerDevice? = null,
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false
)

class DevicesViewModel(
    private val connectivityManager: ConnectivityManager
) : ViewModel() {

    private val _selectedPeer = MutableStateFlow<PeerDevice?>(null)

    val uiState: StateFlow<DevicesUiState> = combine(
        connectivityManager.state,
        _selectedPeer
    ) { connState, selected ->
        val isConnecting = connState.status is ConnectionStatus.Connecting
        val isConnected = connState.status is ConnectionStatus.Connected
        DevicesUiState(
            connectivityState = connState,
            selectedPeer = selected,
            isConnecting = isConnecting,
            isConnected = isConnected
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DevicesUiState()
    )

    // No auto-scan in init: scanning only starts once the permission gate
    // confirms every runtime permission and device state is satisfied.

    fun startScan() {
        viewModelScope.launch {
            connectivityManager.startDiscovery()
        }
    }

    fun selectPeer(peer: PeerDevice) {
        _selectedPeer.value = peer
    }

    fun connectToSelected() {
        val peer = _selectedPeer.value ?: return
        viewModelScope.launch {
            connectivityManager.connectToDevice(peer)
        }
    }
}
