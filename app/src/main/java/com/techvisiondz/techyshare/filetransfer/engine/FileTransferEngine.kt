package com.techvisiondz.techyshare.filetransfer.engine

import com.techvisiondz.techyshare.connectivity.transport.TransportChannel
import com.techvisiondz.techyshare.domain.model.FileItem
import com.techvisiondz.techyshare.domain.model.PeerDevice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * A pending SAS (short authentication string) verification prompt shown to the
 * user before a secure session is trusted. Both devices must display the same
 * [sasCode]; the user confirms the match explicitly.
 */
data class PendingHandshake(
    val id: String,
    val sasCode: String,
    val isIncoming: Boolean,
    val peerLabel: String
)

interface FileTransferEngine {
    val activeSessions: Flow<List<TransferSession>>

    /** Handshake verification prompts awaiting explicit user confirmation. */
    val pendingHandshakes: StateFlow<List<PendingHandshake>>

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

    /**
     * Resolves a pending [PendingHandshake] prompt. [approved] must only be
     * true when the user verified the SAS codes match on both devices.
     */
    fun respondToHandshake(handshakeId: String, approved: Boolean)
}
