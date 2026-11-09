package com.techvisiondz.techyshare.domain.model

sealed interface ConnectionStatus {
    object Disconnected : ConnectionStatus
    object Discovering : ConnectionStatus
    data class Connecting(val deviceName: String) : ConnectionStatus
    data class Connected(
        val peer: PeerDevice,
        val transport: ConnectionType
    ) : ConnectionStatus
}
