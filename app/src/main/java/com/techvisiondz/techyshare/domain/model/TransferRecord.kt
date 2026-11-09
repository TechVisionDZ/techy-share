package com.techvisiondz.techyshare.domain.model

data class TransferRecord(
    val id: String,
    val fileName: String,
    val fileSize: Long,
    val isIncoming: Boolean,
    val status: TransferStatus,
    val timestamp: Long,
    val peerDeviceName: String,
    val connectionType: ConnectionType
)
