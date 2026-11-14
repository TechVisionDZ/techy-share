package com.techvisiondz.techyshare.presentation.receive

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techvisiondz.techyshare.connectivity.ConnectivityManager
import com.techvisiondz.techyshare.connectivity.transport.WifiDirectTransport
import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.model.PeerDevice
import com.techvisiondz.techyshare.domain.repository.SettingsRepository
import com.techvisiondz.techyshare.filetransfer.engine.PendingHandshake
import com.techvisiondz.techyshare.filetransfer.engine.RealFileTransferEngine
import com.techvisiondz.techyshare.filetransfer.protocol.TransferProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ReceiveUiState(
    val isReceivingActive: Boolean = true,
    val deviceName: String = "TechyShare_Device",
    val securityPrompt: PendingHandshake? = null,
    val incomingRequest: PeerDevice? = null,
    val incomingFileName: String = "",
    val incomingFileSize: Long = 0L
)

class ReceiveViewModel(
    private val connectivityManager: ConnectivityManager,
    settingsRepository: SettingsRepository,
    private val fileTransferEngine: RealFileTransferEngine
) : ViewModel() {

    private val _isReceivingActive = MutableStateFlow(true)

    val uiState: StateFlow<ReceiveUiState> = combine(
        _isReceivingActive,
        settingsRepository.getSettings(),
        fileTransferEngine.pendingIncomingOffer,
        fileTransferEngine.pendingHandshakes
    ) { active, settings, pendingOffer, handshakes ->
        val senderPeer = if (pendingOffer != null) {
            PeerDevice(
                id = pendingOffer.offer.sessionId,
                name = pendingOffer.offer.senderDeviceName,
                address = pendingOffer.remoteAddress,
                connectionType = if (pendingOffer.remoteAddress.contains(":")) ConnectionType.BLUETOOTH else ConnectionType.WIFI_DIRECT
            )
        } else null

        ReceiveUiState(
            isReceivingActive = active,
            deviceName = settings.deviceName,
            securityPrompt = handshakes.firstOrNull { it.isIncoming },
            incomingRequest = senderPeer,
            incomingFileName = pendingOffer?.offer?.fileName ?: "",
            incomingFileSize = pendingOffer?.offer?.fileSize ?: 0L
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReceiveUiState()
    )

    init {
        startReceiving()
    }

    fun toggleReceiving(active: Boolean) {
        _isReceivingActive.value = active
        viewModelScope.launch {
            if (active) {
                connectivityManager.startReceivingMode()
                fileTransferEngine.startServer(TransferProtocol.DEFAULT_PORT)
            } else {
                connectivityManager.stopReceivingMode()
                fileTransferEngine.stopServer()
            }
        }
    }

    private fun startReceiving() {
        viewModelScope.launch {
            connectivityManager.startReceivingMode()
            fileTransferEngine.startServer(TransferProtocol.DEFAULT_PORT)
        }
    }

    fun acceptIncoming() {
        val pending = fileTransferEngine.pendingIncomingOffer.value ?: return
        viewModelScope.launch {
            fileTransferEngine.acceptIncomingTransfer(
                sessionId = pending.offer.sessionId,
                channel = WifiDirectTransport()
            )
        }
    }

    fun declineIncoming() {
        viewModelScope.launch {
            fileTransferEngine.declineIncomingTransfer()
        }
    }

    fun respondToSecurityPrompt(handshakeId: String, approved: Boolean) {
        fileTransferEngine.respondToHandshake(handshakeId, approved)
    }
}
