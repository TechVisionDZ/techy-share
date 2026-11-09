package com.techvisiondz.techyshare.connectivity

import com.techvisiondz.techyshare.connectivity.model.ConnectivityState
import com.techvisiondz.techyshare.domain.model.PeerDevice
import kotlinx.coroutines.flow.StateFlow

interface ConnectivityManager {
    val state: StateFlow<ConnectivityState>

    suspend fun startDiscovery()
    suspend fun stopDiscovery()
    suspend fun connectToDevice(peer: PeerDevice)
    suspend fun disconnect()
    suspend fun startReceivingMode()
    suspend fun stopReceivingMode()
}
