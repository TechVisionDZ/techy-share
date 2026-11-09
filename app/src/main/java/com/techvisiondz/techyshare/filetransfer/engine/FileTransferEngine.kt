package com.techvisiondz.techyshare.filetransfer.engine

import com.techvisiondz.techyshare.connectivity.transport.TransportChannel
import com.techvisiondz.techyshare.domain.model.FileItem
import com.techvisiondz.techyshare.domain.model.PeerDevice
import kotlinx.coroutines.flow.Flow

interface FileTransferEngine {
    val activeSessions: Flow<List<TransferSession>>

    suspend fun sendFiles(
        peer: PeerDevice,
        files: List<FileItem>,
        channel: TransportChannel
    ): TransferSession

    suspend fun acceptIncomingTransfer(
        sessionId: String,
        channel: TransportChannel
    )

    suspend fun cancelTransfer(sessionId: String)
}
