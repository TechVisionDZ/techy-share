package com.techvisiondz.techyshare.filetransfer.protocol

sealed interface ProtocolMessage {
    val sessionId: String

    data class TransferOffer(
        override val sessionId: String,
        val senderDeviceName: String,
        val fileName: String,
        val fileSize: Long,
        val mimeType: String,
        val checksumSha256: String = ""
    ) : ProtocolMessage

    data class TransferAccept(
        override val sessionId: String
    ) : ProtocolMessage

    data class TransferDecline(
        override val sessionId: String,
        val reason: String = "User declined"
    ) : ProtocolMessage

    data class FileHeader(
        override val sessionId: String,
        val fileName: String,
        val fileSize: Long,
        val mimeType: String,
        val checksumSha256: String = ""
    ) : ProtocolMessage

    data class BatchOffer(
        override val sessionId: String,
        val senderDeviceName: String,
        val batchId: String,
        val totalFiles: Int,
        val totalSize: Long
    ) : ProtocolMessage

    data class BatchFileHeader(
        override val sessionId: String,
        val relativePath: String,
        val fileName: String,
        val fileSize: Long,
        val mimeType: String,
        val checksumSha256: String = ""
    ) : ProtocolMessage

    data class BatchAck(
        override val sessionId: String,
        val isSuccess: Boolean,
        val message: String,
        val completedCount: Int,
        val failedCount: Int
    ) : ProtocolMessage

    data class TransferAck(
        override val sessionId: String,
        val isSuccess: Boolean,
        val message: String = "OK"
    ) : ProtocolMessage

    /**
     * Sent by the initiator after the last file chunk to signal that all file
     * data has been transmitted and the receiver should finalize and ACK.
     */
    data class TransferEnd(
        override val sessionId: String
    ) : ProtocolMessage
}
