package com.techvisiondz.techyshare.data.filetransfer

import com.techvisiondz.techyshare.connectivity.transport.TransportChannel
import com.techvisiondz.techyshare.domain.model.FileItem
import com.techvisiondz.techyshare.domain.model.PeerDevice
import com.techvisiondz.techyshare.domain.model.TransferStatus
import com.techvisiondz.techyshare.filetransfer.engine.FileTransferEngine
import com.techvisiondz.techyshare.filetransfer.engine.PendingHandshake
import com.techvisiondz.techyshare.filetransfer.engine.TransferProgress
import com.techvisiondz.techyshare.filetransfer.engine.TransferSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FakeFileTransferEngine : FileTransferEngine {

    private val _activeSessions = MutableStateFlow<List<TransferSession>>(emptyList())
    override val activeSessions: Flow<List<TransferSession>> = _activeSessions.asStateFlow()

    private val _pendingHandshakes = MutableStateFlow<List<PendingHandshake>>(emptyList())
    override val pendingHandshakes: StateFlow<List<PendingHandshake>> =
        _pendingHandshakes.asStateFlow()

    override suspend fun sendFiles(
        peer: PeerDevice,
        files: List<FileItem>,
        channel: TransportChannel
    ): TransferSession {
        val session = FakeTransferSession(
            sessionId = "session_${System.currentTimeMillis()}",
            peerDevice = peer,
            currentFile = files.firstOrNull() ?: FileItem("0", "Sample.txt", "", 1024, "text/plain"),
            isIncoming = false
        )
        _activeSessions.value = _activeSessions.value + session
        return session
    }

    override suspend fun acceptIncomingTransfer(
        sessionId: String,
        channel: TransportChannel
    ) {
        // Placeholder for accepting incoming stream
    }

    override suspend fun cancelTransfer(sessionId: String) {
        _activeSessions.value = _activeSessions.value.filterNot { it.sessionId == sessionId }
    }

    override fun respondToHandshake(handshakeId: String, approved: Boolean) {
        // Fake engine never produces handshake prompts.
    }
}

private class FakeTransferSession(
    override val sessionId: String,
    override val peerDevice: PeerDevice,
    override val currentFile: FileItem,
    override val isIncoming: Boolean
) : TransferSession {

    private val _status = MutableStateFlow(TransferStatus.IN_PROGRESS)
    override val status: StateFlow<TransferStatus> = _status.asStateFlow()

    private val _progress = MutableStateFlow(
        TransferProgress(
            bytesTransferred = currentFile.sizeBytes / 2,
            totalBytes = currentFile.sizeBytes,
            speedBytesPerSec = 15_000_000L,
            etaSeconds = 2L
        )
    )
    override val progress: StateFlow<TransferProgress> = _progress.asStateFlow()

    override suspend fun cancel() {
        _status.value = TransferStatus.CANCELLED
    }
}
