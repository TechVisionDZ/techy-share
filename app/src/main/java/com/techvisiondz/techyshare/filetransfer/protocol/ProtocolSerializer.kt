package com.techvisiondz.techyshare.filetransfer.protocol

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

    fun writeTransferOffer(dos: DataOutputStream, offer: ProtocolMessage.TransferOffer) {
        writeHeader(dos, TransferProtocol.MSG_TRANSFER_OFFER)
        dos.writeUTF(offer.sessionId)
        dos.writeUTF(offer.senderDeviceName)
        dos.writeUTF(offer.fileName)
        dos.writeLong(offer.fileSize)
        dos.writeUTF(offer.mimeType)
        dos.writeUTF(offer.checksumSha256)
        dos.flush()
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
        dos.writeUTF(accept.sessionId)
        dos.flush()
    }

    fun readTransferAccept(dis: DataInputStream): ProtocolMessage.TransferAccept {
        val sessionId = dis.readUTF()
        return ProtocolMessage.TransferAccept(sessionId)
    }

    fun writeTransferDecline(dos: DataOutputStream, decline: ProtocolMessage.TransferDecline) {
        writeHeader(dos, TransferProtocol.MSG_TRANSFER_DECLINE)
        dos.writeUTF(decline.sessionId)
        dos.writeUTF(decline.reason)
        dos.flush()
    }

    fun readTransferDecline(dis: DataInputStream): ProtocolMessage.TransferDecline {
        val sessionId = dis.readUTF()
        val reason = dis.readUTF()
        return ProtocolMessage.TransferDecline(sessionId, reason)
    }

    fun writeTransferAck(dos: DataOutputStream, ack: ProtocolMessage.TransferAck) {
        writeHeader(dos, TransferProtocol.MSG_TRANSFER_ACK)
        dos.writeUTF(ack.sessionId)
        dos.writeBoolean(ack.isSuccess)
        dos.writeUTF(ack.message)
        dos.flush()
    }

    fun readTransferAck(dis: DataInputStream): ProtocolMessage.TransferAck {
        val sessionId = dis.readUTF()
        val isSuccess = dis.readBoolean()
        val message = dis.readUTF()
        return ProtocolMessage.TransferAck(sessionId, isSuccess, message)
    }

    fun writeFileHeader(dos: DataOutputStream, header: ProtocolMessage.FileHeader) {
        writeHeader(dos, TransferProtocol.MSG_FILE_HEADER)
        dos.writeUTF(header.sessionId)
        dos.writeUTF(header.fileName)
        dos.writeLong(header.fileSize)
        dos.writeUTF(header.mimeType)
        dos.writeUTF(header.checksumSha256)
        dos.flush()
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
