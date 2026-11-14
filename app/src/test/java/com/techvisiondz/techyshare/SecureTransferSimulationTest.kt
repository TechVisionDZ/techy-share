package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.filetransfer.protocol.ProtocolMessage
import com.techvisiondz.techyshare.filetransfer.protocol.ProtocolSerializer
import com.techvisiondz.techyshare.filetransfer.protocol.TransferProtocol
import com.techvisiondz.techyshare.security.SecureChannel
import com.techvisiondz.techyshare.security.SecureException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking

/**
 * End-to-end encrypted transfer simulations over in-memory pipes.
 *
 * These tests exercise the exact wire protocol used by
 * RealFileTransferEngine (handshake -> offer -> accept -> file headers ->
 * chunked payload -> end -> ack) with AES-256-GCM framing, SHA-256 integrity
 * verification and temporary-file semantics — without requiring Android
 * framework classes. They do NOT test physical Wi-Fi Direct or Bluetooth
 * transports.
 */
class SecureTransferSimulationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class Pipe(val input: PipedInputStream, val output: PipedOutputStream)

    private fun pipePair(): Pair<Pipe, Pipe> {
        val aToB = PipedOutputStream()
        val aToBIn = PipedInputStream(aToB, 1024 * 1024)
        val bToA = PipedOutputStream()
        val bToAIn = PipedInputStream(bToA, 1024 * 1024)
        return Pipe(aToBIn, bToA) to Pipe(bToAIn, aToB)
    }

    private data class TestFile(val name: String, val data: ByteArray) {
        val size get() = data.size.toLong()
        val sha256: String
            get() = MessageDigest.getInstance("SHA-256")
                .digest(data).joinToString("") { "%02x".format(it) }
    }

    /**
     * Runs a complete simulated transfer. [tamper] may wrap the initiator's
     * output stream to corrupt frames in transit.
     */
    private fun runTransfer(
        files: List<TestFile>,
        tamper: ((OutputStream) -> OutputStream)? = null
    ): Pair<List<Throwable>, File> = runBlocking {
        val (a, b) = pipePair()
        val senderOut = tamper?.invoke(a.output) ?: a.output
        val errors = mutableListOf<Throwable>()
        val scope = CoroutineScope(Dispatchers.IO)

        val initiator = scope.async {
            try {
                val channel = SecureChannel.initiator(a.input, senderOut, "sim-session") { true }
                // OFFER for first file
                val first = files.first()
                channel.send(
                    TransferProtocol.MSG_TRANSFER_OFFER,
                    ProtocolSerializer.encodeBody(
                        ProtocolMessage.TransferOffer(
                            "sim-session", "Sender", first.name, first.size, "application/octet-stream", first.sha256
                        )
                    )
                )
                val resp = channel.receive()
                if (resp.type == TransferProtocol.MSG_TRANSFER_DECLINE) return@async

                files.forEachIndexed { index, file ->
                    if (index > 0) {
                        channel.send(
                            TransferProtocol.MSG_FILE_HEADER,
                            ProtocolSerializer.encodeBody(
                                ProtocolMessage.FileHeader(
                                    "sim-session", file.name, file.size, "application/octet-stream", file.sha256
                                )
                            )
                        )
                    }
                    var offset = 0
                    val chunk = ByteArray(16 * 1024)
                    while (offset < file.data.size) {
                        val n = minOf(chunk.size, file.data.size - offset)
                        System.arraycopy(file.data, offset, chunk, 0, n)
                        channel.send(TransferProtocol.MSG_FILE_CHUNK, chunk.copyOf(n))
                        offset += n
                    }
                }
                channel.send(
                    TransferProtocol.MSG_TRANSFER_END,
                    ProtocolSerializer.encodeBody(ProtocolMessage.TransferEnd("sim-session"))
                )
                channel.receive() // ACK
                channel.close()
            } catch (t: Throwable) {
                errors.add(t)
                runCatching { senderOut.close() }
            }
        }

        val responder = scope.async {
            try {
                val channel = SecureChannel.responder(b.input, b.output) { true }
                val offerFrame = channel.receive()
                val offer = ProtocolSerializer.decodeBody(
                    TransferProtocol.MSG_TRANSFER_OFFER, offerFrame.payload
                ) as ProtocolMessage.TransferOffer
                channel.send(
                    TransferProtocol.MSG_TRANSFER_ACCEPT,
                    ProtocolSerializer.encodeBody(ProtocolMessage.TransferAccept(offer.sessionId))
                )

                val destDir = tempFolder.newFolder("dest")
                var name = offer.fileName
                var size = offer.fileSize
                var checksum = offer.checksumSha256
                var done = false
                while (!done) {
                    val target = File(destDir, TransferProtocol.sanitizeFileName(name))
                    val temp = File(destDir, "${target.name}.tmp")
                    val digest = MessageDigest.getInstance("SHA-256")
                    var received = 0L
                    FileOutputStream(temp).use { fos ->
                        while (received < size) {
                            val frame = channel.receive()
                            if (frame.type != TransferProtocol.MSG_FILE_CHUNK) {
                                throw SecureException.invalidFrame("expected chunk")
                            }
                            digest.update(frame.payload)
                            fos.write(frame.payload)
                            received += frame.payload.size
                        }
                    }
                    val computed = digest.digest().joinToString("") { "%02x".format(it) }
                    if (checksum.isNotBlank() && computed != checksum) {
                        temp.delete()
                        throw SecureException.integrity("checksum mismatch")
                    }
                    temp.renameTo(target)

                    val next = channel.receive()
                    when (next.type) {
                        TransferProtocol.MSG_FILE_HEADER -> {
                            val h = ProtocolSerializer.decodeBody(
                                TransferProtocol.MSG_FILE_HEADER, next.payload
                            ) as ProtocolMessage.FileHeader
                            name = h.fileName; size = h.fileSize; checksum = h.checksumSha256
                        }
                        TransferProtocol.MSG_TRANSFER_END -> done = true
                        else -> throw SecureException.invalidFrame("unexpected ${next.type}")
                    }
                }
                channel.send(
                    TransferProtocol.MSG_TRANSFER_ACK,
                    ProtocolSerializer.encodeBody(
                        ProtocolMessage.TransferAck("sim-session", true, "ok")
                    )
                )
                channel.close()
            } catch (t: Throwable) {
                errors.add(t)
                runCatching { b.output.close() }
            }
        }

        awaitAll(initiator, responder)
        errors to tempFolder.root
    }

    @Test
    fun `single small file transfers encrypted and verifies`() {
        val data = "Hello Techy Share!".toByteArray()
        val (errors, _) = runTransfer(listOf(TestFile("hello.txt", data)))
        assertTrue("Transfer errors: $errors", errors.isEmpty())
        val received = File(tempFolder.root, "dest/hello.txt")
        assertTrue(received.isFile)
        assertArrayEquals(data, received.readBytes())
    }

    @Test
    fun `large file streams through encrypted chunks`() {
        val data = ByteArray(300 * 1024) { (it % 251).toByte() }
        val (errors, _) = runTransfer(listOf(TestFile("big.bin", data)))
        assertTrue("Transfer errors: $errors", errors.isEmpty())
        val received = File(tempFolder.root, "dest/big.bin")
        assertArrayEquals(data, received.readBytes())
    }

    @Test
    fun `multiple files transfer in order`() {
        val files = listOf(
            TestFile("one.txt", "first".toByteArray()),
            TestFile("two.txt", "second-file".toByteArray()),
            TestFile("three.bin", ByteArray(5000) { it.toByte() })
        )
        val (errors, _) = runTransfer(files)
        assertTrue("Transfer errors: $errors", errors.isEmpty())
        files.forEach { f ->
            val received = File(tempFolder.root, "dest/${f.name}")
            assertTrue("Missing ${f.name}", received.isFile)
            assertArrayEquals(f.data, received.readBytes())
        }
    }

    @Test
    fun `empty file transfers`() {
        val (errors, _) = runTransfer(listOf(TestFile("empty.bin", ByteArray(0))))
        assertTrue("Transfer errors: $errors", errors.isEmpty())
        val received = File(tempFolder.root, "dest/empty.bin")
        assertTrue(received.isFile)
        assertEquals(0, received.length())
    }

    @Test
    fun `unicode and arabic filenames transfer`() {
        val files = listOf(
            TestFile("ملف-تجريبي.txt", "arabic".toByteArray()),
            TestFile("файл.txt", "cyrillic".toByteArray()),
            TestFile("emoji-📄.txt", "unicode".toByteArray())
        )
        val (errors, _) = runTransfer(files)
        assertTrue("Transfer errors: $errors", errors.isEmpty())
        files.forEach { f ->
            assertTrue(File(tempFolder.root, "dest/${f.name}").isFile)
        }
    }

    @Test
    fun `tampered encrypted frame aborts transfer`() {
        // Initiator flush order: HELLO, CONFIRM, OFFER — corrupt the OFFER.
        var flushCount = 0
        val tamper: (OutputStream) -> OutputStream = { out ->
            object : OutputStream() {
                private val buf = ByteArrayOutputStream()
                override fun write(b: Int) { buf.write(b) }
                override fun write(b: ByteArray, off: Int, len: Int) { buf.write(b, off, len) }
                override fun flush() {
                    val frame = buf.toByteArray(); buf.reset()
                    flushCount++
                    if (flushCount == 3) {
                        frame[frame.size - 1] = (frame[frame.size - 1] + 1).toByte()
                    }
                    out.write(frame); out.flush()
                }
                override fun close() { out.close() }
            }
        }
        val data = ByteArray(4096) { it.toByte() }
        val (errors, _) = runTransfer(listOf(TestFile("victim.bin", data)), tamper)
        assertTrue("Expected transfer failure", errors.isNotEmpty())
        // No completed file may be left behind.
        val destDir = File(tempFolder.root, "dest")
        val leftovers = destDir.listFiles()?.filter { !it.name.endsWith(".tmp") } ?: emptyList()
        assertTrue("Tampered transfer must not produce files: $leftovers", leftovers.isEmpty())
        // Temp file must have been cleaned up.
        val tmps = destDir.listFiles()?.filter { it.name.endsWith(".tmp") } ?: emptyList()
        assertTrue("Temp files must be cleaned: $tmps", tmps.isEmpty())
    }

    @Test
    fun `interrupted transfer fails cleanly`() {
        val data = ByteArray(200 * 1024) { it.toByte() }
        runBlocking {
            val (a, b) = pipePair()
            val scope = CoroutineScope(Dispatchers.IO)
            val errors = java.util.concurrent.CopyOnWriteArrayList<Throwable>()

            val sender = scope.async {
                try {
                    val channel = SecureChannel.initiator(a.input, a.output, "cut-session") { true }
                    channel.send(
                        TransferProtocol.MSG_TRANSFER_OFFER,
                        ProtocolSerializer.encodeBody(
                            ProtocolMessage.TransferOffer("cut-session", "S", "big.bin", data.size.toLong(), "application/octet-stream", "")
                        )
                    )
                    channel.receive()
                    // Send a few chunks then abruptly close.
                    repeat(4) {
                        channel.send(TransferProtocol.MSG_FILE_CHUNK, data.copyOfRange(it * 1024, (it + 1) * 1024))
                    }
                    channel.close()
                    a.output.close()
                } catch (t: Throwable) { errors.add(t) }
            }
            val receiver = scope.async {
                try {
                    val channel = SecureChannel.responder(b.input, b.output) { true }
                    channel.receive()
                    channel.send(TransferProtocol.MSG_TRANSFER_ACCEPT, ProtocolSerializer.encodeBody(ProtocolMessage.TransferAccept("cut-session")))
                    var received = 0L
                    val total = data.size.toLong()
                    while (received < total) {
                        val frame = channel.receive()
                        received += frame.payload.size
                    }
                } catch (t: Throwable) { errors.add(t) }
            }
            awaitAll(sender, receiver)
            assertTrue("Interrupted transfer must surface an error", errors.isNotEmpty())
        }
    }
}
