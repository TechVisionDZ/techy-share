package com.techvisiondz.techyshare.domain.model

data class PeerDevice(
    val id: String,
    val name: String,
    val address: String,
    val deviceType: String = "Android Device",
    val connectionType: ConnectionType = ConnectionType.WIFI_DIRECT,
    val signalStrength: Int = 100, // percentage 0-100
    val isAvailable: Boolean = true
)
