package com.techvisiondz.techyshare.filetransfer.protocol

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

object ProtocolSerializer {

    fun writeHeader(dos: DataOutputStream, msgType: Byte) {
        dos.writeInt(TransferProtocol.MAGIC_HEADER)
        dos.writeByte(TransferProtocol.PROTOCOL_VERSION.toInt())
        dos.writeByte(msgType.toInt())
    }

    fun verifyHeader(dis: DataInputStream): Byte {
        val magic = dis.readInt()
        if (magic != TransferProtocol.MAGIC_HEADER) {
            throw IOException("Invalid protocol magic header: $magic")
        }
        val version = dis.readByte()
        if (version != TransferProtocol.PROTOCOL_VERSION) {
            throw IOException("Unsupported protocol version: $version")
        }
        return dis.readByte()
    }

    // ------------------------------------------------------------------
    // Body-only codec used inside encrypted SecureChannel frames. The frame
    // type byte carries the message type, so bodies contain only fields.
    // ------------------------------------------------------------------

    fun encodeBody(message: ProtocolMessage): ByteArray {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        when (message) {
            is ProtocolMessage.TransferOffer -> writeTransferOfferBody(dos, message)
            is ProtocolMessage.TransferAccept -> writeTransferAcceptBody(dos, message)
            is ProtocolMessage.TransferDecline -> writeTransferDeclineBody(dos, message)
            is ProtocolMessage.FileHeader -> writeFileHeaderBody(dos, message)
            is ProtocolMessage.TransferAck -> writeTransferAckBody(dos, message)
            is ProtocolMessage.TransferEnd -> writeTransferEndBody(dos, message)
            else -> throw IOException("Message type cannot be sent inside a secure frame")
        }
        dos.flush()
        return baos.toByteArray()
    }

    fun decodeBody(msgType: Byte, bytes: ByteArray): ProtocolMessage {
        val dis = DataInputStream(ByteArrayInputStream(bytes))
        return when (msgType) {
            TransferProtocol.MSG_TRANSFER_OFFER -> readTransferOffer(dis)
            TransferProtocol.MSG_TRANSFER_ACCEPT -> readTransferAccept(dis)
            TransferProtocol.MSG_TRANSFER_DECLINE -> readTransferDecline(dis)
            TransferProtocol.MSG_FILE_HEADER -> readFileHeader(dis)
            TransferProtocol.MSG_TRANSFER_ACK -> readTransferAck(dis)
            TransferProtocol.MSG_TRANSFER_END -> readTransferEnd(dis)
            else -> throw IOException("Unknown secure message type: $msgType")
        }
    }

    // ------------------------------------------------------------------
    // Legacy plaintext header + body writers (kept for compatibility/tests).
    // ------------------------------------------------------------------

    fun writeTransferOffer(dos: DataOutputStream, offer: ProtocolMessage.TransferOffer) {
        writeHeader(dos, TransferProtocol.MSG_TRANSFER_OFFER)
        writeTransferOfferBody(dos, offer)
        dos.flush()
    }

    private fun writeTransferOfferBody(dos: DataOutputStream, offer: ProtocolMessage.TransferOffer) {
        dos.writeUTF(offer.sessionId)
        dos.writeUTF(offer.senderDeviceName)
        dos.writeUTF(offer.fileName)
        dos.writeLong(offer.fileSize)
        dos.writeUTF(offer.mimeType)
        dos.writeUTF(offer.checksumSha256)
    }

    fun readTransferOffer(dis: DataInputStream, sessionIdOverride: String? = null): ProtocolMessage.TransferOffer {
        val sessionId = sessionIdOverride ?: dis.readUTF()
        val senderDeviceName = dis.readUTF()
        val fileName = dis.readUTF()
        val fileSize = dis.readLong()
        val mimeType = dis.readUTF()
        val checksumSha256 = try { dis.readUTF() } catch (_: Exception) { "" }
        return ProtocolMessage.TransferOffer(sessionId, senderDeviceName, fileName, fileSize, mimeType, checksumSha256)
    }

    fun writeTransferAccept(dos: DataOutputStream, accept: ProtocolMessage.TransferAccept) {
        writeHeader(dos, TransferProtocol.MSG_TRANSFER_ACCEPT)
        writeTransferAcceptBody(dos, accept)
        dos.flush()
    }

    private fun writeTransferAcceptBody(dos: DataOutputStream, accept: ProtocolMessage.TransferAccept) {
        dos.writeUTF(accept.sessionId)
    }

    fun readTransferAccept(dis: DataInputStream): ProtocolMessage.TransferAccept {
        val sessionId = dis.readUTF()
        return ProtocolMessage.TransferAccept(sessionId)
    }

    fun writeTransferDecline(dos: DataOutputStream, decline: ProtocolMessage.TransferDecline) {
        writeHeader(dos, TransferProtocol.MSG_TRANSFER_DECLINE)
        writeTransferDeclineBody(dos, decline)
        dos.flush()
    }

    private fun writeTransferDeclineBody(dos: DataOutputStream, decline: ProtocolMessage.TransferDecline) {
        dos.writeUTF(decline.sessionId)
        dos.writeUTF(decline.reason)
    }

    fun readTransferDecline(dis: DataInputStream): ProtocolMessage.TransferDecline {
        val sessionId = dis.readUTF()
        val reason = dis.readUTF()
        return ProtocolMessage.TransferDecline(sessionId, reason)
    }

    fun writeTransferAck(dos: DataOutputStream, ack: ProtocolMessage.TransferAck) {
        writeHeader(dos, TransferProtocol.MSG_TRANSFER_ACK)
        writeTransferAckBody(dos, ack)
        dos.flush()
    }

    private fun writeTransferAckBody(dos: DataOutputStream, ack: ProtocolMessage.TransferAck) {
        dos.writeUTF(ack.sessionId)
        dos.writeBoolean(ack.isSuccess)
        dos.writeUTF(ack.message)
    }

    fun readTransferAck(dis: DataInputStream): ProtocolMessage.TransferAck {
        val sessionId = dis.readUTF()
        val isSuccess = dis.readBoolean()
        val message = dis.readUTF()
        return ProtocolMessage.TransferAck(sessionId, isSuccess, message)
    }

    fun writeTransferEnd(dos: DataOutputStream, end: ProtocolMessage.TransferEnd) {
        writeHeader(dos, TransferProtocol.MSG_TRANSFER_END)
        writeTransferEndBody(dos, end)
        dos.flush()
    }

    private fun writeTransferEndBody(dos: DataOutputStream, end: ProtocolMessage.TransferEnd) {
        dos.writeUTF(end.sessionId)
    }

    fun readTransferEnd(dis: DataInputStream): ProtocolMessage.TransferEnd {
        val sessionId = dis.readUTF()
        return ProtocolMessage.TransferEnd(sessionId)
    }

    fun writeFileHeader(dos: DataOutputStream, header: ProtocolMessage.FileHeader) {
        writeHeader(dos, TransferProtocol.MSG_FILE_HEADER)
        writeFileHeaderBody(dos, header)
        dos.flush()
    }

    private fun writeFileHeaderBody(dos: DataOutputStream, header: ProtocolMessage.FileHeader) {
        dos.writeUTF(header.sessionId)
        dos.writeUTF(header.fileName)
        dos.writeLong(header.fileSize)
        dos.writeUTF(header.mimeType)
        dos.writeUTF(header.checksumSha256)
    }

    fun readFileHeader(dis: DataInputStream): ProtocolMessage.FileHeader {
        val sessionId = dis.readUTF()
        val fileName = dis.readUTF()
        val fileSize = dis.readLong()
        val mimeType = dis.readUTF()
        val checksumSha256 = try { dis.readUTF() } catch (_: Exception) { "" }
        return ProtocolMessage.FileHeader(sessionId, fileName, fileSize, mimeType, checksumSha256)
    }

    fun writeBatchOffer(dos: DataOutputStream, offer: ProtocolMessage.BatchOffer) {
        writeHeader(dos, TransferProtocol.MSG_BATCH_OFFER)
        dos.writeUTF(offer.sessionId)
        dos.writeUTF(offer.senderDeviceName)
        dos.writeUTF(offer.batchId)
        dos.writeInt(offer.totalFiles)
        dos.writeLong(offer.totalSize)
        dos.flush()
    }

    fun readBatchOffer(dis: DataInputStream): ProtocolMessage.BatchOffer {
        val sessionId = dis.readUTF()
        val senderDeviceName = dis.readUTF()
        val batchId = dis.readUTF()
        val totalFiles = dis.readInt()
        val totalSize = dis.readLong()
        return ProtocolMessage.BatchOffer(sessionId, senderDeviceName, batchId, totalFiles, totalSize)
    }

    fun writeBatchFileHeader(dos: DataOutputStream, header: ProtocolMessage.BatchFileHeader) {
        writeHeader(dos, TransferProtocol.MSG_BATCH_FILE_HEADER)
        dos.writeUTF(header.sessionId)
        dos.writeUTF(header.relativePath)
        dos.writeUTF(header.fileName)
        dos.writeLong(header.fileSize)
        dos.writeUTF(header.mimeType)
        dos.writeUTF(header.checksumSha256)
        dos.flush()
    }

    fun readBatchFileHeader(dis: DataInputStream): ProtocolMessage.BatchFileHeader {
        val sessionId = dis.readUTF()
        val relativePath = dis.readUTF()
        val fileName = dis.readUTF()
        val fileSize = dis.readLong()
        val mimeType = dis.readUTF()
        val checksumSha256 = try { dis.readUTF() } catch (_: Exception) { "" }
        return ProtocolMessage.BatchFileHeader(sessionId, relativePath, fileName, fileSize, mimeType, checksumSha256)
    }

    fun writeBatchAck(dos: DataOutputStream, ack: ProtocolMessage.BatchAck) {
        writeHeader(dos, TransferProtocol.MSG_BATCH_ACK)
        dos.writeUTF(ack.sessionId)
        dos.writeBoolean(ack.isSuccess)
        dos.writeUTF(ack.message)
        dos.writeInt(ack.completedCount)
        dos.writeInt(ack.failedCount)
        dos.flush()
    }

    fun readBatchAck(dis: DataInputStream): ProtocolMessage.BatchAck {
        val sessionId = dis.readUTF()
        val isSuccess = dis.readBoolean()
        val message = dis.readUTF()
        val completedCount = dis.readInt()
        val failedCount = dis.readInt()
        return ProtocolMessage.BatchAck(sessionId, isSuccess, message, completedCount, failedCount)
    }
}
