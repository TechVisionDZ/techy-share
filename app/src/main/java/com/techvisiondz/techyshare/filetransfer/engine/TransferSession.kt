package com.techvisiondz.techyshare.filetransfer.engine

import com.techvisiondz.techyshare.domain.model.FileItem
import com.techvisiondz.techyshare.domain.model.PeerDevice
import com.techvisiondz.techyshare.domain.model.TransferStatus
import kotlinx.coroutines.flow.StateFlow

interface TransferSession {
    val sessionId: String
    val peerDevice: PeerDevice
    val currentFile: FileItem
    val isIncoming: Boolean
    val status: StateFlow<TransferStatus>
    val progress: StateFlow<TransferProgress>

    suspend fun cancel()
}
