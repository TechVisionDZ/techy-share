package com.techvisiondz.techyshare.filetransfer.engine

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.net.Uri
import com.techvisiondz.techyshare.connectivity.transport.TransportChannel
import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.model.FileItem
import com.techvisiondz.techyshare.domain.model.PeerDevice
import com.techvisiondz.techyshare.domain.model.TransferRecord
import com.techvisiondz.techyshare.domain.model.TransferStatus
import com.techvisiondz.techyshare.domain.repository.SettingsRepository
import com.techvisiondz.techyshare.domain.repository.TransferHistoryRepository
import com.techvisiondz.techyshare.filetransfer.protocol.ProtocolMessage
import com.techvisiondz.techyshare.filetransfer.protocol.ProtocolSerializer
import com.techvisiondz.techyshare.filetransfer.protocol.TransferProtocol
import com.techvisiondz.techyshare.notifications.TransferNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.UUID

class RealFileTransferEngine(
    private val context: Context,
    private val historyRepository: TransferHistoryRepository,
    private val settingsRepository: SettingsRepository
) : FileTransferEngine {

    private val engineScope = CoroutineScope(Dispatchers.IO + Job())
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null

    @Suppress("DEPRECATION")
    private val bluetoothAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var btServerSocket: BluetoothServerSocket? = null
    private var btServerJob: Job? = null

    private val _activeSessions = MutableStateFlow<List<TransferSession>>(emptyList())
    override val activeSessions: Flow<List<TransferSession>> = _activeSessions.asStateFlow()

    private val notifier = TransferNotifier(context, settingsRepository)

    val pendingIncomingOffer = MutableStateFlow<PendingOffer?>(null)

    init {
        cleanupOrphanedTempFiles()
        startServer()
        observeSessionTerminalStatuses()
    }

    /**
     * Observes every active session's status and posts a purely local
     * notification when a transfer reaches a terminal state (completed,
     * failed or cancelled). Deduplicated per session so each transfer
     * notifies exactly once, regardless of how many status emissions occur.
     */
    private fun observeSessionTerminalStatuses() {
        val notifiedSessions = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        engineScope.launch {
            _activeSessions.collect { sessions ->
                sessions.forEach { session ->
                    engineScope.launch {
                        var lastStatus: TransferStatus? = null
                        session.status.collect { status ->
                            if (status in TERMINAL_STATUSES &&
                                lastStatus !in TERMINAL_STATUSES &&
                                notifiedSessions.add(session.sessionId)
                            ) {
                                notifier.notifyTransferResult(
                                    isIncoming = session.isIncoming,
                                    status = status,
                                    fileName = session.currentFile.name
                                )
                            }
                            lastStatus = status
                        }
                    }
                }
            }
        }
    }

    private companion object {
        private val TERMINAL_STATUSES =
            setOf(TransferStatus.COMPLETED, TransferStatus.FAILED, TransferStatus.CANCELLED)
    }

    private fun cleanupOrphanedTempFiles() {
        try {
            val destDir = TransferProtocol.getDestinationDirectory(context)
            destDir.listFiles()?.forEach { file ->
                if (file.isDirectory) {
                    file.listFiles()?.forEach { subFile ->
                        if (subFile.name.endsWith(".tmp") && System.currentTimeMillis() - subFile.lastModified() > 3600_000L) {
                            subFile.delete()
                        }
                    }
                } else if (file.name.endsWith(".tmp") && System.currentTimeMillis() - file.lastModified() > 3600_000L) {
                    file.delete()
                }
            }
        } catch (_: Exception) {}
    }

    fun startServer(port: Int = TransferProtocol.DEFAULT_PORT) {
        if (serverJob?.isActive != true) {
            serverJob = engineScope.launch {
                try {
                    serverSocket = ServerSocket(port)
                    while (isActive && serverSocket?.isClosed == false) {
                        val clientSocket = serverSocket!!.accept()
                        handleIncomingConnection(
                            clientSocket.inputStream,
                            clientSocket.outputStream,
                            clientSocket.inetAddress?.hostAddress ?: "Wi-Fi Device"
                        ) {
                            try { clientSocket.close() } catch (_: Exception) {}
                        }
                    }
                } catch (e: Exception) {}
            }
        }

        if (btServerJob?.isActive != true) {
            btServerJob = engineScope.launch {
                try {
                    if (bluetoothAdapter != null && bluetoothAdapter.isEnabled) {
                        @SuppressLint("MissingPermission")
                        btServerSocket = bluetoothAdapter.listenUsingRfcommWithServiceRecord("TechyShare", TransferProtocol.TECHY_SHARE_UUID)
                        while (isActive && btServerSocket != null) {
                            val btSocket = btServerSocket!!.accept()
                            @SuppressLint("MissingPermission")
                            val remoteAddr = btSocket.remoteDevice?.address ?: "Bluetooth Device"
                            handleIncomingConnection(
                                btSocket.inputStream,
                                btSocket.outputStream,
                                remoteAddr
                            ) {
                                try { btSocket.close() } catch (_: Exception) {}
                            }
                        }
                    }
                } catch (e: Exception) {}
            }
        }
    }

    fun stopServer() {
        try {
            serverSocket?.close()
            serverJob?.cancel()
            btServerSocket?.close()
            btServerJob?.cancel()
        } catch (e: Exception) {}
    }

    private fun handleIncomingConnection(
        inputStream: InputStream,
        outputStream: OutputStream,
        remoteAddress: String,
        onClose: () -> Unit
    ) {
        engineScope.launch {
            try {
                val dis = DataInputStream(inputStream)
                val msgType = ProtocolSerializer.verifyHeader(dis)

                if (msgType == TransferProtocol.MSG_TRANSFER_OFFER) {
                    val offer = ProtocolSerializer.readTransferOffer(dis)
                    pendingIncomingOffer.value = PendingOffer(
                        offer = offer,
                        inputStream = inputStream,
                        outputStream = outputStream,
                        remoteAddress = remoteAddress,
                        onClose = onClose
                    )
                }
            } catch (e: Exception) {
                onClose()
            }
        }
    }

    suspend fun declineIncomingTransfer() = withContext(Dispatchers.IO) {
        val pending = pendingIncomingOffer.value ?: return@withContext
        pendingIncomingOffer.value = null
        try {
            val dos = DataOutputStream(pending.outputStream)
            ProtocolSerializer.writeTransferDecline(dos, ProtocolMessage.TransferDecline(pending.offer.sessionId, "User declined transfer"))
        } catch (e: Exception) {}
        finally {
            pending.onClose()
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun sendFiles(
        peer: PeerDevice,
        files: List<FileItem>,
        channel: TransportChannel
    ): TransferSession = withContext(Dispatchers.IO) {
        val firstFile = files.firstOrNull()
            ?: FileItem("0", "File.bin", "", 0, "application/octet-stream")

        val totalBytesAll = files.sumOf { it.sizeBytes }.coerceAtLeast(1L)

        val session = RealTransferSession(
            sessionId = UUID.randomUUID().toString(),
            peerDevice = peer,
            currentFile = firstFile,
            isIncoming = false
        )

        _activeSessions.update { it + session }

        engineScope.launch {
            var socket: Socket? = null
            var btSocket: BluetoothSocket? = null
            try {
                val inputStream: InputStream
                val outputStream: OutputStream

                if (peer.connectionType == ConnectionType.BLUETOOTH) {
                    if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
                        throw IOException("Bluetooth is not enabled")
                    }
                    bluetoothAdapter.cancelDiscovery()
                    val device = bluetoothAdapter.getRemoteDevice(peer.address)
                        ?: throw IOException("Bluetooth device not found: ${peer.address}")
                    btSocket = device.createRfcommSocketToServiceRecord(TransferProtocol.TECHY_SHARE_UUID)
                    btSocket.connect()
                    inputStream = btSocket.inputStream
                    outputStream = btSocket.outputStream
                } else {
                    val targetIp = if (peer.address.isNotBlank()) peer.address else "192.168.49.1"
                    socket = Socket(targetIp, TransferProtocol.DEFAULT_PORT)
                    socket.soTimeout = 0
                    inputStream = socket.inputStream
                    outputStream = socket.outputStream
                }

                val dos = DataOutputStream(outputStream)
                val dis = DataInputStream(inputStream)

                val appSettings = settingsRepository.getSettings().first()

                // Calculate first file SHA-256 and stream
                val uri0 = Uri.parse(firstFile.uriPath)
                val fileInput0 = context.contentResolver.openInputStream(uri0)
                    ?: throw IOException("Unable to open URI: ${firstFile.uriPath}")
                val digest0 = MessageDigest.getInstance("SHA-256")
                val buffer0 = ByteArray(TransferProtocol.BUFFER_SIZE)
                fileInput0.use { input ->
                    var bytesRead: Int
                    while (input.read(buffer0).also { bytesRead = it } != -1) {
                        digest0.update(buffer0, 0, bytesRead)
                    }
                }
                val checksum0 = digest0.digest().joinToString("") { "%02x".format(it) }

                // 1. Send Transfer Offer with SHA-256 checksum
                val offer = ProtocolMessage.TransferOffer(
                    sessionId = session.sessionId,
                    senderDeviceName = appSettings.deviceName,
                    fileName = firstFile.name,
                    fileSize = firstFile.sizeBytes,
                    mimeType = firstFile.mimeType,
                    checksumSha256 = checksum0
                )
                ProtocolSerializer.writeTransferOffer(dos, offer)

                // 2. Read Accept or Decline
                val responseType = ProtocolSerializer.verifyHeader(dis)
                if (responseType == TransferProtocol.MSG_TRANSFER_DECLINE) {
                    session.updateStatus(TransferStatus.CANCELLED)
                    recordHistorySession(session, firstFile.name, firstFile.sizeBytes, TransferStatus.CANCELLED)
                    return@launch
                } else if (responseType != TransferProtocol.MSG_TRANSFER_ACCEPT) {
                    session.updateStatus(TransferStatus.FAILED)
                    recordHistorySession(session, firstFile.name, firstFile.sizeBytes, TransferStatus.FAILED)
                    return@launch
                }

                // 3. Stream File Payload(s)
                session.updateStatus(TransferStatus.IN_PROGRESS)
                var totalBytesTransferredSoFar = 0L
                val startTime = System.currentTimeMillis()

                for ((index, fileItem) in files.withIndex()) {
                    val fileUri = Uri.parse(fileItem.uriPath)
                    val fileInput = context.contentResolver.openInputStream(fileUri)
                        ?: throw IOException("Unable to open URI: ${fileItem.uriPath}")

                    val fileDigest = MessageDigest.getInstance("SHA-256")
                    val buffer = ByteArray(TransferProtocol.BUFFER_SIZE)
                    val fileTotalBytes = fileItem.sizeBytes
                    var fileBytesTransferred = 0L
                    var lastUpdate = System.currentTimeMillis()

                    fileInput.use { input ->
                        var bytesRead: Int
                        while (input.read(buffer).also { bytesRead = it } != -1) {
                            if (session.status.value == TransferStatus.CANCELLED) {
                                session.updateStatus(TransferStatus.CANCELLED)
                                recordHistorySession(session, fileItem.name, fileItem.sizeBytes, TransferStatus.CANCELLED)
                                return@launch
                            }

                            fileDigest.update(buffer, 0, bytesRead)
                            dos.write(buffer, 0, bytesRead)
                            fileBytesTransferred += bytesRead
                            totalBytesTransferredSoFar += bytesRead

                            val now = System.currentTimeMillis()
                            if (now - lastUpdate >= 300 || fileBytesTransferred == fileTotalBytes) {
                                lastUpdate = now
                                val elapsedMs = (now - startTime).coerceAtLeast(1)
                                val speed = (totalBytesTransferredSoFar * 1000) / elapsedMs
                                val remainingBytes = (totalBytesAll - totalBytesTransferredSoFar).coerceAtLeast(0)
                                val eta = if (speed > 0) remainingBytes / speed else 0L

                                session.updateProgress(
                                    TransferProgress(
                                        bytesTransferred = totalBytesTransferredSoFar,
                                        totalBytes = totalBytesAll,
                                        speedBytesPerSec = speed,
                                        etaSeconds = eta
                                    )
                                )
                            }
                        }
                        dos.flush()
                    }

                    if (index > 0) {
                        val fileChecksum = fileDigest.digest().joinToString("") { "%02x".format(it) }
                        val fileHeader = ProtocolMessage.FileHeader(
                            sessionId = session.sessionId,
                            fileName = fileItem.name,
                            fileSize = fileItem.sizeBytes,
                            mimeType = fileItem.mimeType,
                            checksumSha256 = fileChecksum
                        )
                        ProtocolSerializer.writeFileHeader(dos, fileHeader)
                    }

                    recordHistorySession(session, fileItem.name, fileItem.sizeBytes, TransferStatus.COMPLETED)
                }

                // 4. Read Ack
                val ackType = ProtocolSerializer.verifyHeader(dis)
                if (ackType == TransferProtocol.MSG_TRANSFER_ACK) {
                    val ack = ProtocolSerializer.readTransferAck(dis)
                    if (ack.isSuccess) {
                        session.updateStatus(TransferStatus.COMPLETED)
                    } else {
                        session.updateStatus(TransferStatus.FAILED)
                    }
                }
            } catch (e: Exception) {
                session.updateStatus(TransferStatus.FAILED)
            } finally {
                try { socket?.close() } catch (_: Exception) {}
                try { btSocket?.close() } catch (_: Exception) {}
            }
        }

        session
    }

    override suspend fun acceptIncomingTransfer(
        sessionId: String,
        channel: TransportChannel
    ) = withContext(Dispatchers.IO) {
        val pending = pendingIncomingOffer.value ?: return@withContext
        pendingIncomingOffer.value = null

        val offer = pending.offer
        val incomingFileItem = FileItem(
            id = offer.sessionId,
            name = offer.fileName,
            uriPath = "",
            sizeBytes = offer.fileSize,
            mimeType = offer.mimeType
        )

        val senderPeer = PeerDevice(
            id = offer.sessionId,
            name = offer.senderDeviceName,
            address = pending.remoteAddress,
            connectionType = if (pending.remoteAddress.contains(":")) ConnectionType.BLUETOOTH else ConnectionType.WIFI_DIRECT
        )

        val session = RealTransferSession(
            sessionId = offer.sessionId,
            peerDevice = senderPeer,
            currentFile = incomingFileItem,
            isIncoming = true
        )

        _activeSessions.update { it + session }

        engineScope.launch {
            val dos = DataOutputStream(pending.outputStream)
            val dis = DataInputStream(pending.inputStream)

            try {
                ProtocolSerializer.writeTransferAccept(dos, ProtocolMessage.TransferAccept(offer.sessionId))
                session.updateStatus(TransferStatus.IN_PROGRESS)

                val destDir = TransferProtocol.getDestinationDirectory(context)
                var currentFileName = offer.fileName
                var currentFileSize = offer.fileSize
                var expectedChecksum = offer.checksumSha256
                var filesReceivedCount = 0

                while (isActive) {
                    val targetFile = TransferProtocol.getUniqueTargetFile(destDir, "", currentFileName)
                    val tempFile = File(destDir, "${targetFile.name}.tmp")

                    val buffer = ByteArray(TransferProtocol.BUFFER_SIZE)
                    val fileDigest = MessageDigest.getInstance("SHA-256")
                    var bytesReceived = 0L
                    val totalBytes = currentFileSize
                    val startTime = System.currentTimeMillis()
                    var lastUpdate = System.currentTimeMillis()

                    FileOutputStream(tempFile).use { fos ->
                        while (bytesReceived < totalBytes) {
                            val toRead = (totalBytes - bytesReceived).coerceAtMost(buffer.size.toLong()).toInt()
                            val bytesRead = dis.read(buffer, 0, toRead)
                            if (bytesRead == -1) break

                            fileDigest.update(buffer, 0, bytesRead)
                            fos.write(buffer, 0, bytesRead)
                            bytesReceived += bytesRead

                            val now = System.currentTimeMillis()
                            if (now - lastUpdate >= 300 || bytesReceived == totalBytes) {
                                lastUpdate = now
                                val elapsedMs = (now - startTime).coerceAtLeast(1)
                                val speed = (bytesReceived * 1000) / elapsedMs
                                val remainingBytes = (totalBytes - bytesReceived).coerceAtLeast(0)
                                val eta = if (speed > 0) remainingBytes / speed else 0L

                                session.updateProgress(
                                    TransferProgress(
                                        bytesTransferred = bytesReceived,
                                        totalBytes = totalBytes,
                                        speedBytesPerSec = speed,
                                        etaSeconds = eta
                                    )
                                )
                            }
                        }
                        fos.flush()
                    }

                    // Verify SHA-256 Integrity Checksum
                    val computedChecksum = fileDigest.digest().joinToString("") { "%02x".format(it) }
                    if (expectedChecksum.isNotBlank() && computedChecksum != expectedChecksum) {
                        tempFile.delete()
                        recordHistorySession(session, currentFileName, currentFileSize, TransferStatus.FAILED)
                        throw IOException("SHA-256 integrity verification failed for $currentFileName")
                    }

                    if (bytesReceived >= totalBytes) {
                        tempFile.renameTo(targetFile)
                        filesReceivedCount++
                        recordHistorySession(session, currentFileName, currentFileSize, TransferStatus.COMPLETED)
                    } else {
                        tempFile.delete()
                        recordHistorySession(session, currentFileName, currentFileSize, TransferStatus.FAILED)
                        throw IOException("Incomplete transfer for $currentFileName")
                    }

                    try {
                        val nextMsgType = ProtocolSerializer.verifyHeader(dis)
                        if (nextMsgType == TransferProtocol.MSG_FILE_HEADER) {
                            val fileHeader = ProtocolSerializer.readFileHeader(dis)
                            currentFileName = fileHeader.fileName
                            currentFileSize = fileHeader.fileSize
                            expectedChecksum = fileHeader.checksumSha256
                        } else {
                            break
                        }
                    } catch (e: Exception) {
                        break
                    }
                }

                ProtocolSerializer.writeTransferAck(
                    dos,
                    ProtocolMessage.TransferAck(offer.sessionId, isSuccess = true, message = "Received $filesReceivedCount files successfully")
                )
                session.updateStatus(TransferStatus.COMPLETED)

            } catch (e: Exception) {
                session.updateStatus(TransferStatus.FAILED)
                try {
                    ProtocolSerializer.writeTransferAck(
                        dos,
                        ProtocolMessage.TransferAck(offer.sessionId, isSuccess = false, message = e.message ?: "Failed")
                    )
                } catch (_: Exception) {}
            } finally {
                pending.onClose()
            }
        }
    }

    override suspend fun cancelTransfer(sessionId: String) {
        val session = _activeSessions.value.find { it.sessionId == sessionId } as? RealTransferSession
        session?.cancel()
        _activeSessions.update { list -> list.filterNot { it.sessionId == sessionId } }
    }

    private suspend fun recordHistorySession(
        session: RealTransferSession,
        fileName: String,
        fileSize: Long,
        status: TransferStatus
    ) {
        val record = TransferRecord(
            id = "${session.sessionId}_${fileName.hashCode()}_${System.currentTimeMillis()}",
            fileName = fileName,
            fileSize = fileSize,
            isIncoming = session.isIncoming,
            status = status,
            timestamp = System.currentTimeMillis(),
            peerDeviceName = session.peerDevice.name,
            connectionType = session.peerDevice.connectionType
        )
        historyRepository.addRecord(record)
    }
}

data class PendingOffer(
    val offer: ProtocolMessage.TransferOffer,
    val inputStream: InputStream,
    val outputStream: OutputStream,
    val remoteAddress: String,
    val onClose: () -> Unit
)

class RealTransferSession(
    override val sessionId: String,
    override val peerDevice: PeerDevice,
    override val currentFile: FileItem,
    override val isIncoming: Boolean
) : TransferSession {

    private val _status = MutableStateFlow(TransferStatus.PENDING)
    override val status: StateFlow<TransferStatus> = _status.asStateFlow()

    private val _progress = MutableStateFlow(
        TransferProgress(
            bytesTransferred = 0L,
            totalBytes = currentFile.sizeBytes,
            speedBytesPerSec = 0L,
            etaSeconds = 0L
        )
    )
    override val progress: StateFlow<TransferProgress> = _progress.asStateFlow()

    fun updateStatus(newStatus: TransferStatus) {
        _status.value = newStatus
    }

    fun updateProgress(newProgress: TransferProgress) {
        _progress.value = newProgress
    }

    override suspend fun cancel() {
        _status.value = TransferStatus.CANCELLED
    }
}
