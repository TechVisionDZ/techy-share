package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.filetransfer.protocol.ProtocolMessage
import com.techvisiondz.techyshare.filetransfer.protocol.ProtocolSerializer
import com.techvisiondz.techyshare.filetransfer.protocol.TransferProtocol
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class TransferEngineTest {

    @Test
    fun testFilenameSanitization() {
        val sanitized = TransferProtocol.sanitizeFileName("../bad/path/file:name?.jpg")
        assertEquals("file_name_.jpg", sanitized)

        val blankSanitized = TransferProtocol.sanitizeFileName("   ")
        org.junit.Assert.assertTrue(blankSanitized.startsWith("TechyShare_File_"))
    }

    @Test
    fun testProtocolSerializationRoundtrip() {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)

        val offer = ProtocolMessage.TransferOffer(
            sessionId = "sess_123",
            senderDeviceName = "Sender Phone",
            fileName = "photo.jpg",
            fileSize = 1024L,
            mimeType = "image/jpeg"
        )

        ProtocolSerializer.writeTransferOffer(dos, offer)

        val bais = ByteArrayInputStream(baos.toByteArray())
        val dis = DataInputStream(bais)

        val msgType = ProtocolSerializer.verifyHeader(dis)
        assertEquals(TransferProtocol.MSG_TRANSFER_OFFER, msgType)

        val readOffer = ProtocolSerializer.readTransferOffer(dis)
        assertEquals(offer.sessionId, readOffer.sessionId)
        assertEquals(offer.senderDeviceName, readOffer.senderDeviceName)
        assertEquals(offer.fileName, readOffer.fileName)
        assertEquals(offer.fileSize, readOffer.fileSize)
        assertEquals(offer.mimeType, readOffer.mimeType)
    }

    @Test
    fun testBatchOfferSerializationRoundtrip() {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)

        val batchOffer = ProtocolMessage.BatchOffer(
            sessionId = "batch_sess",
            senderDeviceName = "Sender Phone",
            batchId = "batch_001",
            totalFiles = 5,
            totalSize = 5000L
        )

        ProtocolSerializer.writeBatchOffer(dos, batchOffer)

        val bais = ByteArrayInputStream(baos.toByteArray())
        val dis = DataInputStream(bais)

        val msgType = ProtocolSerializer.verifyHeader(dis)
        assertEquals(TransferProtocol.MSG_BATCH_OFFER, msgType)

        val readBatch = ProtocolSerializer.readBatchOffer(dis)
        assertEquals(batchOffer.sessionId, readBatch.sessionId)
        assertEquals(batchOffer.batchId, readBatch.batchId)
        assertEquals(batchOffer.totalFiles, readBatch.totalFiles)
        assertEquals(batchOffer.totalSize, readBatch.totalSize)
    }
}
