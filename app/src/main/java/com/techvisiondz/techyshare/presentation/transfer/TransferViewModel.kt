package com.techvisiondz.techyshare.presentation.transfer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techvisiondz.techyshare.connectivity.transport.WifiDirectTransport
import com.techvisiondz.techyshare.domain.model.FileItem
import com.techvisiondz.techyshare.domain.model.PeerDevice
import com.techvisiondz.techyshare.domain.model.TransferStatus
import com.techvisiondz.techyshare.filetransfer.engine.FileTransferEngine
import com.techvisiondz.techyshare.filetransfer.engine.PendingHandshake
import com.techvisiondz.techyshare.filetransfer.engine.TransferProgress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TransferUiState(
    val peerDevice: PeerDevice? = null,
    val files: List<FileItem> = emptyList(),
    val currentFileIndex: Int = 0,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = 0L,
    val status: TransferStatus = TransferStatus.IN_PROGRESS,
    val isPaused: Boolean = false,
    val securityPrompt: PendingHandshake? = null
) {
    val currentFile: FileItem?
        get() = files.getOrNull(currentFileIndex)

    val progressPercentage: Float
        get() = if (totalBytes > 0) (bytesTransferred.toFloat() / totalBytes) * 100f else 0f
}

class TransferViewModel(
    private val fileTransferEngine: FileTransferEngine
) : ViewModel() {

    private val _uiState = MutableStateFlow(TransferUiState())
    val uiState: StateFlow<TransferUiState> = _uiState.asStateFlow()

    private var currentSessionId: String? = null

    fun initTransferSession(peer: PeerDevice, files: List<FileItem>) {
        val total = files.sumOf { it.sizeBytes }
        _uiState.update {
            TransferUiState(
                peerDevice = peer,
                files = files,
                totalBytes = if (total > 0) total else 1L,
                status = TransferStatus.IN_PROGRESS
            )
        }

        viewModelScope.launch {
            launch {
                fileTransferEngine.pendingHandshakes.collect { handshakes ->
                    _uiState.update {
                        it.copy(securityPrompt = handshakes.firstOrNull { h -> !h.isIncoming })
                    }
                }
            }
            val session = fileTransferEngine.sendFiles(peer, files, WifiDirectTransport())
            currentSessionId = session.sessionId

            launch {
                session.status.collect { status ->
                    _uiState.update { it.copy(status = status) }
                }
            }
            launch {
                session.progress.collect { progress ->
                    _uiState.update {
                        it.copy(
                            bytesTransferred = progress.bytesTransferred,
                            totalBytes = progress.totalBytes.coerceAtLeast(1L),
                            speedBytesPerSec = progress.speedBytesPerSec,
                            etaSeconds = progress.etaSeconds
                        )
                    }
                }
            }
        }
    }

    fun respondToSecurityPrompt(handshakeId: String, approved: Boolean) {
        fileTransferEngine.respondToHandshake(handshakeId, approved)
    }

    fun togglePause() {
        _uiState.update { it.copy(isPaused = !it.isPaused) }
    }

    fun cancelTransfer() {
        val sessionId = currentSessionId
        if (sessionId != null) {
            viewModelScope.launch {
                fileTransferEngine.cancelTransfer(sessionId)
            }
        }
        _uiState.update { it.copy(status = TransferStatus.CANCELLED) }
    }
}
