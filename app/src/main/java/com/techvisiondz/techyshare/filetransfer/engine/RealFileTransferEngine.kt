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
import com.techvisiondz.techyshare.security.SecureChannel
import com.techvisiondz.techyshare.security.SecureException
import com.techvisiondz.techyshare.security.SecureProtocol
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.withTimeoutOrNull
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

    private val _pendingHandshakes = MutableStateFlow<List<PendingHandshake>>(emptyList())
    override val pendingHandshakes: StateFlow<List<PendingHandshake>> =
        _pendingHandshakes.asStateFlow()

    private val handshakeCompletions = mutableMapOf<String, CompletableDeferred<Boolean>>()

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

        /** Socket read timeout applied while the secure handshake is in progress. */
        private const val HANDSHAKE_SOCKET_TIMEOUT_MS = 130_000

        /** Upper bound for a single declared file size (8 TiB) — sanity only. */
        private const val MAX_FILE_SIZE_BYTES = 8L * 1024 * 1024 * 1024 * 1024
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
                            inputStream = clientSocket.inputStream,
                            outputStream = clientSocket.outputStream,
                            remoteAddress = clientSocket.inetAddress?.hostAddress ?: "Wi-Fi Device",
                            setReadTimeout = { ms ->
                                try { clientSocket.soTimeout = ms } catch (_: Exception) {}
                            },
                            onClose = {
                                try { clientSocket.close() } catch (_: Exception) {}
                            }
                        )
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
                                inputStream = btSocket.inputStream,
                                outputStream = btSocket.outputStream,
                                remoteAddress = remoteAddr,
                                setReadTimeout = { _ -> /* RFCOMM sockets have no soTimeout */ },
                                onClose = {
                                    try { btSocket.close() } catch (_: Exception) {}
                                }
                            )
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

    /**
     * Responder side: runs the authenticated ECDH handshake (including the
     * user-facing SAS confirmation), then reads the encrypted transfer offer.
     * Nothing is exposed to the UI until the secure session is established.
     */
    private fun handleIncomingConnection(
        inputStream: InputStream,
        outputStream: OutputStream,
        remoteAddress: String,
        setReadTimeout: (Int) -> Unit,
        onClose: () -> Unit
    ) {
        engineScope.launch {
            var channel: SecureChannel? = null
            try {
                setReadTimeout(HANDSHAKE_SOCKET_TIMEOUT_MS)
                channel = SecureChannel.responder(inputStream, outputStream) { sas ->
                    requestUserConfirmation(
                        isIncoming = true,
                        sasCode = sas,
                        peerLabel = remoteAddress
                    )
                }
                setReadTimeout(0)

                val offerFrame = channel.receive()
                if (offerFrame.type != TransferProtocol.MSG_TRANSFER_OFFER) {
                    throw SecureException.invalidFrame(
                        "Expected transfer offer, got type ${offerFrame.type}"
                    )
                }
                val offer = ProtocolSerializer.decodeBody(
                    TransferProtocol.MSG_TRANSFER_OFFER,
                    offerFrame.payload
                ) as ProtocolMessage.TransferOffer
                validateOfferMetadata(offer, channel.sessionId)

                pendingIncomingOffer.value?.onClose()
                pendingIncomingOffer.value = PendingOffer(
                    offer = offer,
                    channel = channel,
                    remoteAddress = remoteAddress,
                    onClose = onClose
                )
            } catch (e: Exception) {
                try { channel?.close() } catch (_: Exception) {}
                onClose()
            }
        }
    }

    private fun validateOfferMetadata(
        offer: ProtocolMessage.TransferOffer,
        expectedSessionId: String
    ) {
        if (offer.sessionId != expectedSessionId) {
            throw SecureException.invalidMetadata("Offer session id mismatch")
        }
        if (offer.fileSize < 0 || offer.fileSize > MAX_FILE_SIZE_BYTES) {
            throw SecureException.invalidMetadata("Invalid file size: ${offer.fileSize}")
        }
        if (offer.fileName.isBlank() || offer.fileName.length > SecureProtocol.MAX_METADATA_STRING_LENGTH) {
            throw SecureException.invalidMetadata("Invalid file name")
        }
        if (offer.senderDeviceName.length > SecureProtocol.MAX_METADATA_STRING_LENGTH ||
            offer.mimeType.length > SecureProtocol.MAX_METADATA_STRING_LENGTH ||
            offer.checksumSha256.length > 256
        ) {
            throw SecureException.invalidMetadata("Invalid offer metadata")
        }
    }

    private fun validateFileHeaderMetadata(
        header: ProtocolMessage.FileHeader,
        expectedSessionId: String
    ) {
        if (header.sessionId != expectedSessionId) {
            throw SecureException.invalidMetadata("File header session id mismatch")
        }
        if (header.fileSize < 0 || header.fileSize > MAX_FILE_SIZE_BYTES) {
            throw SecureException.invalidMetadata("Invalid file size: ${header.fileSize}")
        }
        if (header.fileName.isBlank() || header.fileName.length > SecureProtocol.MAX_METADATA_STRING_LENGTH ||
            header.mimeType.length > SecureProtocol.MAX_METADATA_STRING_LENGTH ||
            header.checksumSha256.length > 256
        ) {
            throw SecureException.invalidMetadata("Invalid file header metadata")
        }
    }

    /**
     * Registers a pending SAS verification prompt and suspends until the user
     * responds (or the handshake times out). The deferred is completed by
     * [respondToHandshake].
     */
    private suspend fun requestUserConfirmation(
        isIncoming: Boolean,
        sasCode: String,
        peerLabel: String
    ): Boolean {
        val id = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<Boolean>()
        synchronized(handshakeCompletions) {
            handshakeCompletions[id] = deferred
        }
        _pendingHandshakes.update { list ->
            list + PendingHandshake(
                id = id,
                sasCode = sasCode,
                isIncoming = isIncoming,
                peerLabel = peerLabel
            )
        }
        return try {
            withTimeoutOrNull(SecureProtocol.HANDSHAKE_USER_TIMEOUT_MS) {
                deferred.await()
            } ?: false
        } finally {
            _pendingHandshakes.update { list -> list.filterNot { it.id == id } }
            synchronized(handshakeCompletions) {
                handshakeCompletions.remove(id)
            }
        }
    }

    override fun respondToHandshake(handshakeId: String, approved: Boolean) {
        val deferred = synchronized(handshakeCompletions) {
            handshakeCompletions[handshakeId]
        }
        deferred?.complete(approved)
    }

    suspend fun declineIncomingTransfer() = withContext(Dispatchers.IO) {
        val pending = pendingIncomingOffer.value ?: return@withContext
        pendingIncomingOffer.value = null
        try {
            pending.channel.send(
                TransferProtocol.MSG_TRANSFER_DECLINE,
                ProtocolSerializer.encodeBody(
                    ProtocolMessage.TransferDecline(pending.offer.sessionId, "User declined transfer")
                )
            )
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
            var secureChannel: SecureChannel? = null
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
                    socket.soTimeout = HANDSHAKE_SOCKET_TIMEOUT_MS
                    inputStream = socket.inputStream
                    outputStream = socket.outputStream
                }

                session.updateStatus(TransferStatus.CONNECTING)

                // Authenticated secure session: ephemeral ECDH + user-verified SAS.
                secureChannel = SecureChannel.initiator(
                    inputStream,
                    outputStream,
                    session.sessionId
                ) { sas ->
                    requestUserConfirmation(
                        isIncoming = false,
                        sasCode = sas,
                        peerLabel = peer.name
                    )
                }
                socket?.soTimeout = 0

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

                // 1. Send Transfer Offer (encrypted) with SHA-256 checksum
                val offer = ProtocolMessage.TransferOffer(
                    sessionId = session.sessionId,
                    senderDeviceName = appSettings.deviceName,
                    fileName = firstFile.name,
                    fileSize = firstFile.sizeBytes,
                    mimeType = firstFile.mimeType,
                    checksumSha256 = checksum0
                )
                secureChannel.send(
                    TransferProtocol.MSG_TRANSFER_OFFER,
                    ProtocolSerializer.encodeBody(offer)
                )

                // 2. Read Accept or Decline (encrypted)
                val response = secureChannel.receive()
                when (response.type) {
                    TransferProtocol.MSG_TRANSFER_DECLINE -> {
                        session.updateStatus(TransferStatus.CANCELLED)
                        recordHistorySession(session, firstFile.name, firstFile.sizeBytes, TransferStatus.CANCELLED)
                        return@launch
                    }
                    TransferProtocol.MSG_TRANSFER_ACCEPT -> Unit
                    else -> throw SecureException.invalidFrame(
                        "Expected accept/decline, got type ${response.type}"
                    )
                }

                // 3. Stream File Payload(s) as authenticated encrypted chunks
                session.updateStatus(TransferStatus.IN_PROGRESS)
                var totalBytesTransferredSoFar = 0L
                val startTime = System.currentTimeMillis()

                for ((index, fileItem) in files.withIndex()) {
                    if (index > 0) {
                        // FileHeader precedes that file's chunks.
                        val fileUriForHeader = Uri.parse(fileItem.uriPath)
                        val headerDigest = MessageDigest.getInstance("SHA-256")
                        context.contentResolver.openInputStream(fileUriForHeader)?.use { input ->
                            val buffer = ByteArray(TransferProtocol.BUFFER_SIZE)
                            var bytesRead: Int
                            while (input.read(buffer).also { bytesRead = it } != -1) {
                                headerDigest.update(buffer, 0, bytesRead)
                            }
                        } ?: throw IOException("Unable to open URI: ${fileItem.uriPath}")
                        val fileChecksum = headerDigest.digest().joinToString("") { "%02x".format(it) }
                        secureChannel.send(
                            TransferProtocol.MSG_FILE_HEADER,
                            ProtocolSerializer.encodeBody(
                                ProtocolMessage.FileHeader(
                                    sessionId = session.sessionId,
                                    fileName = fileItem.name,
                                    fileSize = fileItem.sizeBytes,
                                    mimeType = fileItem.mimeType,
                                    checksumSha256 = fileChecksum
                                )
                            )
                        )
                    }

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
                            secureChannel.send(
                                TransferProtocol.MSG_FILE_CHUNK,
                                buffer.copyOf(bytesRead)
                            )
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
                    }

                    recordHistorySession(session, fileItem.name, fileItem.sizeBytes, TransferStatus.COMPLETED)
                }

                // 4. Signal end of file data, then read final Ack
                secureChannel.send(
                    TransferProtocol.MSG_TRANSFER_END,
                    ProtocolSerializer.encodeBody(ProtocolMessage.TransferEnd(session.sessionId))
                )

                val ackFrame = secureChannel.receive()
                if (ackFrame.type == TransferProtocol.MSG_TRANSFER_ACK) {
                    val ack = ProtocolSerializer.decodeBody(
                        TransferProtocol.MSG_TRANSFER_ACK,
                        ackFrame.payload
                    ) as ProtocolMessage.TransferAck
                    if (ack.isSuccess) {
                        session.updateStatus(TransferStatus.COMPLETED)
                    } else {
                        session.updateStatus(TransferStatus.FAILED)
                    }
                } else {
                    session.updateStatus(TransferStatus.FAILED)
                }
            } catch (e: Exception) {
                session.updateStatus(TransferStatus.FAILED)
            } finally {
                try { secureChannel?.close() } catch (_: Exception) {}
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
        val secureChannel = pending.channel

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
            try {
                secureChannel.send(
                    TransferProtocol.MSG_TRANSFER_ACCEPT,
                    ProtocolSerializer.encodeBody(ProtocolMessage.TransferAccept(offer.sessionId))
                )
                session.updateStatus(TransferStatus.IN_PROGRESS)

                val destDir = TransferProtocol.getDestinationDirectory(context)
                var currentFileName = offer.fileName
                var currentFileSize = offer.fileSize
                var expectedChecksum = offer.checksumSha256
                var filesReceivedCount = 0
                var transferComplete = false

                while (isActive && !transferComplete) {
                    // Validate remote metadata before touching the filesystem.
                    if (currentFileName.isBlank() ||
                        currentFileSize < 0 || currentFileSize > MAX_FILE_SIZE_BYTES
                    ) {
                        throw SecureException.invalidMetadata("Invalid incoming file metadata")
                    }

                    val targetFile = TransferProtocol.getUniqueTargetFile(destDir, "", currentFileName)
                    val tempFile = File(destDir, "${targetFile.name}.tmp")

                    val fileDigest = MessageDigest.getInstance("SHA-256")
                    var bytesReceived = 0L
                    val totalBytes = currentFileSize
                    val startTime = System.currentTimeMillis()
                    var lastUpdate = System.currentTimeMillis()

                    FileOutputStream(tempFile).use { fos ->
                        while (bytesReceived < totalBytes) {
                            val frame = secureChannel.receive()
                            if (frame.type != TransferProtocol.MSG_FILE_CHUNK) {
                                throw SecureException.invalidFrame(
                                    "Expected file chunk, got type ${frame.type}"
                                )
                            }
                            if (frame.payload.isEmpty() ||
                                frame.payload.size > totalBytes - bytesReceived
                            ) {
                                throw SecureException.invalidFrame("Invalid file chunk size")
                            }

                            fileDigest.update(frame.payload)
                            fos.write(frame.payload)
                            bytesReceived += frame.payload.size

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

                    if (session.status.value == TransferStatus.CANCELLED) {
                        tempFile.delete()
                        recordHistorySession(session, currentFileName, currentFileSize, TransferStatus.CANCELLED)
                        return@launch
                    }

                    // Verify SHA-256 Integrity Checksum
                    val computedChecksum = fileDigest.digest().joinToString("") { "%02x".format(it) }
                    if (expectedChecksum.isNotBlank() && computedChecksum != expectedChecksum) {
                        tempFile.delete()
                        recordHistorySession(session, currentFileName, currentFileSize, TransferStatus.FAILED)
                        throw SecureException.integrity(
                            "SHA-256 integrity verification failed for $currentFileName"
                        )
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

                    // Next frame decides: another file header or end of transfer.
                    val nextFrame = secureChannel.receive()
                    when (nextFrame.type) {
                        TransferProtocol.MSG_FILE_HEADER -> {
                            val fileHeader = ProtocolSerializer.decodeBody(
                                TransferProtocol.MSG_FILE_HEADER,
                                nextFrame.payload
                            ) as ProtocolMessage.FileHeader
                            validateFileHeaderMetadata(fileHeader, offer.sessionId)
                            currentFileName = fileHeader.fileName
                            currentFileSize = fileHeader.fileSize
                            expectedChecksum = fileHeader.checksumSha256
                        }
                        TransferProtocol.MSG_TRANSFER_END -> {
                            val end = ProtocolSerializer.decodeBody(
                                TransferProtocol.MSG_TRANSFER_END,
                                nextFrame.payload
                            ) as ProtocolMessage.TransferEnd
                            if (end.sessionId != offer.sessionId) {
                                throw SecureException.invalidMetadata("Transfer end session mismatch")
                            }
                            transferComplete = true
                        }
                        else -> throw SecureException.invalidFrame(
                            "Unexpected frame type ${nextFrame.type} after file data"
                        )
                    }
                }

                secureChannel.send(
                    TransferProtocol.MSG_TRANSFER_ACK,
                    ProtocolSerializer.encodeBody(
                        ProtocolMessage.TransferAck(
                            offer.sessionId,
                            isSuccess = true,
                            message = "Received $filesReceivedCount files successfully"
                        )
                    )
                )
                session.updateStatus(TransferStatus.COMPLETED)

            } catch (e: Exception) {
                session.updateStatus(TransferStatus.FAILED)
                try {
                    secureChannel.send(
                        TransferProtocol.MSG_TRANSFER_ACK,
                        ProtocolSerializer.encodeBody(
                            ProtocolMessage.TransferAck(
                                offer.sessionId,
                                isSuccess = false,
                                message = "Transfer failed"
                            )
                        )
                    )
                } catch (_: Exception) {}
            } finally {
                try { secureChannel.close() } catch (_: Exception) {}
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
    val channel: SecureChannel,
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
