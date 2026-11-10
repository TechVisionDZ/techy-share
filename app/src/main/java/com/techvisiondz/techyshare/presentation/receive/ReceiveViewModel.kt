package com.techvisiondz.techyshare.presentation.receive

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techvisiondz.techyshare.connectivity.ConnectivityManager
import com.techvisiondz.techyshare.connectivity.transport.WifiDirectTransport
import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.model.PeerDevice
import com.techvisiondz.techyshare.domain.repository.SettingsRepository
import com.techvisiondz.techyshare.filetransfer.engine.RealFileTransferEngine
import com.techvisiondz.techyshare.filetransfer.protocol.TransferProtocol
import com.techvisiondz.techyshare.security.PairingPayload
import com.techvisiondz.techyshare.security.PinPairingManager
import com.techvisiondz.techyshare.security.QrCodeGenerator
import com.techvisiondz.techyshare.security.SecurePairingCrypto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Base64
import java.util.UUID

data class ReceiveUiState(
    val isReceivingActive: Boolean = true,
    val deviceName: String = "TechyShare_Device",
    val pinCode: String = "8492",
    val qrBitmap: Bitmap? = null,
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
    private val pinManager = PinPairingManager()

    private val keyPair = SecurePairingCrypto.generateKeyPair()
    private val pinCode = pinManager.generatePin()

    val uiState: StateFlow<ReceiveUiState> = combine(
        _isReceivingActive,
        settingsRepository.getSettings(),
        fileTransferEngine.pendingIncomingOffer
    ) { active, settings, pendingOffer ->
        val senderPeer = if (pendingOffer != null) {
            PeerDevice(
                id = pendingOffer.offer.sessionId,
                name = pendingOffer.offer.senderDeviceName,
                address = pendingOffer.remoteAddress,
                connectionType = if (pendingOffer.remoteAddress.contains(":")) ConnectionType.BLUETOOTH else ConnectionType.WIFI_DIRECT
            )
        } else null

        val nonce = SecurePairingCrypto.generateNonce()
        val payload = PairingPayload(
            sessionId = pendingOffer?.offer?.sessionId ?: UUID.randomUUID().toString(),
            deviceName = settings.deviceName,
            address = "192.168.49.1",
            transport = "WIFI_DIRECT",
            publicKeyBase64 = SecurePairingCrypto.publicKeyToBase64(keyPair.public),
            nonceBase64 = Base64.getEncoder().encodeToString(nonce),
            expiresAt = System.currentTimeMillis() + 300_000L
        )
        val qrBitmap = QrCodeGenerator.createQrBitmap(payload.serialize())

        ReceiveUiState(
            isReceivingActive = active,
            deviceName = settings.deviceName,
            pinCode = pinCode,
            qrBitmap = qrBitmap,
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
}
