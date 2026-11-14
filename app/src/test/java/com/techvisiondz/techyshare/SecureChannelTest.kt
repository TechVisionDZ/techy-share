package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.filetransfer.protocol.ProtocolMessage
import com.techvisiondz.techyshare.filetransfer.protocol.ProtocolSerializer
import com.techvisiondz.techyshare.filetransfer.protocol.TransferProtocol
import com.techvisiondz.techyshare.security.SecureException
import com.techvisiondz.techyshare.security.SecureHandshake
import com.techvisiondz.techyshare.security.SecurePairingCrypto
import com.techvisiondz.techyshare.security.SecureProtocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

/**
 * Phase 17 security tests: handshake, key derivation, SAS, encrypted framing,
 * replay/ordering rejection and tamper detection over in-memory pipes.
 */
class SecureChannelTest {

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private class Pipe(val input: PipedInputStream, val output: PipedOutputStream)

    /** Creates two connected pipe ends: a writes to [a], b reads from [a2bIn] etc. */
    private fun pipePair(): Pair<Pipe, Pipe> {
        val aToB = PipedOutputStream()
        val aToBIn = PipedInputStream(aToB, 1024 * 1024)
        val bToA = PipedOutputStream()
        val bToAIn = PipedInputStream(bToA, 1024 * 1024)
        return Pipe(aToBIn, bToA) to Pipe(bToAIn, aToB)
    }

    private suspend fun handshake(
        initiator: Pipe,
        responder: Pipe,
        sessionId: String = "test-session-1",
        confirmInitiator: suspend (String) -> Boolean = { true },
        confirmResponder: suspend (String) -> Boolean = { true }
    ): Pair<com.techvisiondz.techyshare.security.SecureChannel, com.techvisiondz.techyshare.security.SecureChannel> {
        val sasA = java.util.concurrent.atomic.AtomicReference<String>()
        val sasB = java.util.concurrent.atomic.AtomicReference<String>()
        val iDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.initiator(
                initiator.input, initiator.output, sessionId
            ) { sas -> sasA.set(sas); confirmInitiator(sas) }
        }
        val rDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.responder(
                responder.input, responder.output
            ) { sas -> sasB.set(sas); confirmResponder(sas) }
        }
        val iChan = iDeferred.await()
        val rChan = rDeferred.await()
        assertEquals("SAS codes must match on both devices", sasA.get(), sasB.get())
        return iChan to rChan
    }

    // ------------------------------------------------------------------
    // Key derivation / primitives
    // ------------------------------------------------------------------

    @Test
    fun `HKDF matches RFC 5869 test case 1`() {
        val ikm = ByteArray(22) { 0x0b }
        val salt = ByteArray(13) { it.toByte() } // 0x00..0x0c
        val info = ByteArray(10) { (0xf0 + it).toByte() }
        val prk = SecurePairingCrypto.hkdfExtract(salt, ikm)
        assertEquals(
            "077709362c2e32df0ddc3f0dc47bba6390b6c73bb50f9c3122ec844ad7c2b3e5",
            prk.joinToString("") { "%02x".format(it) }
        )
        val okm = SecurePairingCrypto.hkdfExpand(prk, info, 42)
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            okm.joinToString("") { "%02x".format(it) }
        )
    }

    @Test
    fun `ECDH derived directional keys agree and are separated`() {
        val alice = SecurePairingCrypto.generateKeyPair()
        val bob = SecurePairingCrypto.generateKeyPair()
        val transcript = "transcript-abc".toByteArray()

        val aliceKeys = SecureHandshake.deriveSessionKeys(alice.private, bob.public, transcript)
        val bobKeys = SecureHandshake.deriveSessionKeys(bob.private, alice.public, transcript)

        assertArrayEquals(aliceKeys.initiatorToResponder.encoded, bobKeys.initiatorToResponder.encoded)
        assertArrayEquals(aliceKeys.responderToInitiator.encoded, bobKeys.responderToInitiator.encoded)
        assertArrayEquals(aliceKeys.confirmToken, bobKeys.confirmToken)

        // Directional separation: the two directions must use different keys.
        assertFalse(aliceKeys.initiatorToResponder.encoded.contentEquals(aliceKeys.responderToInitiator.encoded))

        // Different transcripts must produce different key material.
        val otherKeys = SecureHandshake.deriveSessionKeys(
            alice.private, bob.public, "transcript-xyz".toByteArray()
        )
        assertFalse(aliceKeys.initiatorToResponder.encoded.contentEquals(otherKeys.initiatorToResponder.encoded))
    }

    @Test
    fun `SAS code format and transcript sensitivity`() {
        val sas = SecureHandshake.sasCode("abc".toByteArray())
        assertTrue(sas.matches(Regex("\\d{3}-\\d{3}")))
        assertNotEquals(
            SecureHandshake.sasCode("abc".toByteArray()),
            SecureHandshake.sasCode("abd".toByteArray())
        )
    }

    @Test
    fun `AES-GCM rejects wrong key nonce tag and aad`() {
        val key1 = SecurePairingCrypto.hkdfExpand(
            SecurePairingCrypto.hkdfExtract(null, "ikm".toByteArray()), "k1".toByteArray(), 32
        )
        val key2 = SecurePairingCrypto.hkdfExpand(
            SecurePairingCrypto.hkdfExtract(null, "ikm".toByteArray()), "k2".toByteArray(), 32
        )
        val aes1 = javax.crypto.spec.SecretKeySpec(key1, "AES")
        val aes2 = javax.crypto.spec.SecretKeySpec(key2, "AES")
        val aad = "aad".toByteArray()
        val plain = "secret".toByteArray()

        val enc = SecurePairingCrypto.encrypt(plain, aes1, aad)

        // Wrong key
        try {
            SecurePairingCrypto.decrypt(enc, aes2, aad)
            fail("Wrong key must fail")
        } catch (_: Exception) {}

        // Wrong nonce
        val badNonce = enc.iv.copyOf().also { it[0] = (it[0] + 1).toByte() }
        try {
            SecurePairingCrypto.decrypt(com.techvisiondz.techyshare.security.EncryptedData(badNonce, enc.cipherText), aes1, aad)
            fail("Wrong nonce must fail")
        } catch (_: Exception) {}

        // Tampered ciphertext/tag
        val badCt = enc.cipherText.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        try {
            SecurePairingCrypto.decrypt(com.techvisiondz.techyshare.security.EncryptedData(enc.iv, badCt), aes1, aad)
            fail("Tampered tag must fail")
        } catch (_: Exception) {}

        // Tampered AAD
        try {
            SecurePairingCrypto.decrypt(enc, aes1, "other".toByteArray())
            fail("Tampered AAD must fail")
        } catch (_: Exception) {}

        // Random nonces: two encryptions of identical plaintext differ.
        val enc2 = SecurePairingCrypto.encrypt(plain, aes1, aad)
        assertFalse(enc.iv.contentEquals(enc2.iv))
        assertFalse(enc.cipherText.contentEquals(enc2.cipherText))
    }

    // ------------------------------------------------------------------
    // Handshake
    // ------------------------------------------------------------------

    @Test
    fun `valid handshake establishes matching session ids and sas`() = runBlocking {
        val (a, b) = pipePair()
        val (iChan, rChan) = handshake(a, b, sessionId = "session-xyz")
        assertEquals("session-xyz", iChan.sessionId)
        assertEquals("session-xyz", rChan.sessionId)
        iChan.close(); rChan.close()
    }

    @Test
    fun `fresh key material per session`() = runBlocking {
        val (a1, b1) = pipePair()
        val (a2, b2) = pipePair()
        var sas1: String? = null
        var sas2: String? = null
        val d1 = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.initiator(a1.input, a1.output, "s1") { sas -> sas1 = sas; true }
        }
        val e1 = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.responder(b1.input, b1.output) { true }
        }
        d1.await(); e1.await()
        val d2 = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.initiator(a2.input, a2.output, "s2") { sas -> sas2 = sas; true }
        }
        val e2 = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.responder(b2.input, b2.output) { true }
        }
        d2.await(); e2.await()
        assertNotEquals(sas1, sas2)
    }

    @Test
    fun `declined user verification aborts handshake`() = runBlocking {
        val (a, b) = pipePair()
        val iDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.initiator(a.input, a.output, "s") { false }
        }
        val rDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.responder(b.input, b.output) { false }
        }
        try {
            iDeferred.await()
            fail("Initiator must fail when user declines")
        } catch (e: SecureException) {
            assertEquals(SecureException.Category.AUTHENTICATION, e.category)
        }
        try {
            rDeferred.await()
            fail("Responder must fail when user declines")
        } catch (e: SecureException) {
            assertTrue(
                e.category == SecureException.Category.AUTHENTICATION ||
                    e.category == SecureException.Category.TRANSPORT
            )
        }
    }

    @Test
    fun `unsupported handshake version rejected`() = runBlocking {
        val aToB = PipedOutputStream()
        val aToBIn = PipedInputStream(aToB, 4096)
        val payload = ByteArrayOutputStream().let { baos ->
            DataOutputStream(baos).use { dos ->
                dos.writeByte(99) // bogus version
                dos.writeShort(2); dos.write("s".toByteArray())
                dos.write(ByteArray(16) { 1 })
                dos.writeShort(1); dos.write(0)
            }
            baos.toByteArray()
        }
        // Frame: [u32 len][u8 type][payload]
        val frame = ByteArrayOutputStream().let { baos ->
            DataOutputStream(baos).use { dos ->
                dos.writeInt(payload.size)
                dos.writeByte(SecureProtocol.HS_HELLO.toInt())
                dos.write(payload)
            }
            baos.toByteArray()
        }
        aToB.write(frame); aToB.flush()
        try {
            com.techvisiondz.techyshare.security.SecureChannel.responder(
                aToBIn, ByteArrayOutputStream()
            ) { true }
            fail("Must reject unsupported version")
        } catch (e: SecureException) {
            assertEquals(SecureException.Category.HANDSHAKE, e.category)
        }
    }

    // ------------------------------------------------------------------
    // Encrypted framing
    // ------------------------------------------------------------------

    @Test
    fun `encrypted frames roundtrip in both directions`() = runBlocking {
        val (a, b) = pipePair()
        val (iChan, rChan) = handshake(a, b)

        val offerBody = ProtocolSerializer.encodeBody(
            ProtocolMessage.TransferOffer("test-session-1", "Dev", "a.txt", 3, "text/plain", "aa")
        )
        iChan.send(TransferProtocol.MSG_TRANSFER_OFFER, offerBody)
        val f1 = rChan.receive()
        assertEquals(TransferProtocol.MSG_TRANSFER_OFFER, f1.type)
        val offer = ProtocolSerializer.decodeBody(f1.type, f1.payload) as ProtocolMessage.TransferOffer
        assertEquals("a.txt", offer.fileName)

        rChan.send(TransferProtocol.MSG_TRANSFER_ACCEPT, ProtocolSerializer.encodeBody(ProtocolMessage.TransferAccept("test-session-1")))
        val f2 = iChan.receive()
        assertEquals(TransferProtocol.MSG_TRANSFER_ACCEPT, f2.type)

        iChan.close(); rChan.close()
    }

    @Test
    fun `replayed frame rejected by sequence check`() = runBlocking {
        val (a, b) = pipePair()
        val rec = RecordingOutputStream(a.output)
        val sasA = java.util.concurrent.atomic.AtomicReference<String>()
        val sasB = java.util.concurrent.atomic.AtomicReference<String>()
        val iDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.initiator(
                a.input, rec, "s-replay"
            ) { sas -> sasA.set(sas); true }
        }
        val rDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.responder(
                b.input, b.output
            ) { sas -> sasB.set(sas); true }
        }
        val iChan = iDeferred.await()
        val rChan = rDeferred.await()

        iChan.send(TransferProtocol.MSG_FILE_CHUNK, "chunk-one".toByteArray())
        assertEquals("chunk-one".toString(), String(rChan.receive().payload))

        // Inject a byte-exact duplicate of the previous frame: its sequence
        // number repeats, which the receiver must reject.
        val replayed = rec.frames.last()
        a.output.write(replayed)
        a.output.flush()
        try {
            rChan.receive()
            fail("Replayed frame must be rejected")
        } catch (e: SecureException) {
            assertEquals(SecureException.Category.SEQUENCE, e.category)
        }
        iChan.close(); rChan.close()
    }

    @Test
    fun `out-of-order frame rejected by sequence check`() = runBlocking {
        val (a, b) = pipePair()
        val rec = RecordingOutputStream(a.output)
        val iDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.initiator(
                a.input, rec, "s-order"
            ) { true }
        }
        val rDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.responder(
                b.input, b.output
            ) { true }
        }
        val iChan = iDeferred.await()
        val rChan = rDeferred.await()

        // Capture two frames without delivering them, then deliver the second first.
        rec.forwarding = false
        iChan.send(TransferProtocol.MSG_FILE_CHUNK, "first".toByteArray())
        iChan.send(TransferProtocol.MSG_FILE_CHUNK, "second".toByteArray())
        val frame1 = rec.frames[rec.frames.size - 2]
        val frame2 = rec.frames.last()
        a.output.write(frame2)
        a.output.flush()
        try {
            rChan.receive()
            fail("Out-of-order frame must be rejected")
        } catch (e: SecureException) {
            assertEquals(SecureException.Category.SEQUENCE, e.category)
        }
        iChan.close(); rChan.close()
    }

    @Test
    fun `tampered ciphertext fails authentication`() = runBlocking {
        val tamperEnabled = java.util.concurrent.atomic.AtomicBoolean(false)
        val (a, b) = pipePair()
        val tamperOut = TamperingOutputStream(a.output, enabled = { tamperEnabled.get() }) { bytes ->
            val copy = bytes.copyOf()
            copy[copy.size - 1] = (copy[copy.size - 1] + 1).toByte() // flip tag bit
            copy
        }
        val sasA = java.util.concurrent.atomic.AtomicReference<String>()
        val sasB = java.util.concurrent.atomic.AtomicReference<String>()
        val iDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.initiator(
                a.input, tamperOut, "s-tamper"
            ) { sas -> sasA.set(sas); true }
        }
        val rDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.responder(
                b.input, b.output
            ) { sas -> sasB.set(sas); true }
        }
        val iChan = iDeferred.await()
        val rChan = rDeferred.await()

        // Only corrupt post-handshake application frames.
        tamperEnabled.set(true)
        iChan.send(TransferProtocol.MSG_TRANSFER_OFFER, "x".toByteArray())
        try {
            rChan.receive()
            fail("Tampered frame must be rejected")
        } catch (e: SecureException) {
            assertTrue(
                e.category == SecureException.Category.AUTH_TAG ||
                    e.category == SecureException.Category.DECRYPTION ||
                    e.category == SecureException.Category.AUTHENTICATION
            )
        }
        iChan.close(); rChan.close()
    }

    @Test
    fun `invalid frame length rejected before allocation`() = runBlocking {
        val aToB = PipedOutputStream()
        val aToBIn = PipedInputStream(aToB, 4096)
        val bToA = PipedOutputStream()
        val bToAIn = PipedInputStream(bToA, 4096)

        val sasA = java.util.concurrent.atomic.AtomicReference<String>()
        val sasB = java.util.concurrent.atomic.AtomicReference<String>()
        val iDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.initiator(
                bToAIn, aToB, "s-len"
            ) { sas -> sasA.set(sas); true }
        }
        val rDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.responder(
                aToBIn, bToA
            ) { sas -> sasB.set(sas); true }
        }
        val iChan = iDeferred.await()
        val rChan = rDeferred.await()

        // Inject an absurd frame length directly into the responder's input.
        val evil = ByteArrayOutputStream()
        DataOutputStream(evil).use { it.writeInt(Int.MAX_VALUE) }
        aToB.write(evil.toByteArray()); aToB.flush()

        try {
            rChan.receive()
            fail("Oversized frame must be rejected")
        } catch (e: SecureException) {
            assertEquals(SecureException.Category.INVALID_FRAME, e.category)
        }
        iChan.close(); rChan.close()
    }

    @Test
    fun `truncated frame rejected`() = runBlocking {
        val aToB = PipedOutputStream()
        val aToBIn = PipedInputStream(aToB, 4096)
        val bToA = PipedOutputStream()
        val bToAIn = PipedInputStream(bToA, 4096)

        val iDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.initiator(
                bToAIn, aToB, "s-trunc"
            ) { true }
        }
        val rDeferred = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).async {
            com.techvisiondz.techyshare.security.SecureChannel.responder(
                aToBIn, bToA
            ) { true }
        }
        val iChan = iDeferred.await()
        val rChan = rDeferred.await()

        // Valid-looking length, then close before payload completes.
        val evil = ByteArrayOutputStream()
        DataOutputStream(evil).use { it.writeInt(500) }
        aToB.write(evil.toByteArray()); aToB.flush()
        aToB.close()

        try {
            rChan.receive()
            fail("Truncated frame must be rejected")
        } catch (e: SecureException) {
            assertTrue(
                e.category == SecureException.Category.INVALID_FRAME ||
                    e.category == SecureException.Category.TRANSPORT
            )
        }
        iChan.close()
    }

    @Test
    fun `unknown message type rejected by codec`() {
        try {
            ProtocolSerializer.decodeBody(0x7E, "x".toByteArray())
            fail("Unknown type must be rejected")
        } catch (e: java.io.IOException) {}
    }

    @Test
    fun `protocol body codec roundtrips all secure message types`() {
        val sid = "codec-session"
        val messages = listOf<ProtocolMessage>(
            ProtocolMessage.TransferOffer(sid, "Dev", "f.bin", 10, "application/octet-stream", "ab"),
            ProtocolMessage.TransferAccept(sid),
            ProtocolMessage.TransferDecline(sid, "no"),
            ProtocolMessage.FileHeader(sid, "dir/f.bin", 20, "text/plain", "cd"),
            ProtocolMessage.TransferAck(sid, true, "ok"),
            ProtocolMessage.TransferEnd(sid)
        )
        val typeFor = mapOf(
            ProtocolMessage.TransferOffer::class to TransferProtocol.MSG_TRANSFER_OFFER,
            ProtocolMessage.TransferAccept::class to TransferProtocol.MSG_TRANSFER_ACCEPT,
            ProtocolMessage.TransferDecline::class to TransferProtocol.MSG_TRANSFER_DECLINE,
            ProtocolMessage.FileHeader::class to TransferProtocol.MSG_FILE_HEADER,
            ProtocolMessage.TransferAck::class to TransferProtocol.MSG_TRANSFER_ACK,
            ProtocolMessage.TransferEnd::class to TransferProtocol.MSG_TRANSFER_END
        )
        messages.forEach { msg ->
            val type = typeFor[msg::class]!!
            val decoded = ProtocolSerializer.decodeBody(type, ProtocolSerializer.encodeBody(msg))
            assertEquals(msg, decoded)
        }
    }

    /**
     * Records every flushed frame and optionally forwards it. Used to replay
     * or reorder frames at the byte level.
     */
    private class RecordingOutputStream(
        private val delegate: java.io.OutputStream
    ) : java.io.OutputStream() {
        val frames = java.util.concurrent.CopyOnWriteArrayList<ByteArray>()
        var forwarding = true
        private val buffer = ByteArrayOutputStream()

        override fun write(b: Int) { buffer.write(b) }
        override fun write(b: ByteArray, off: Int, len: Int) { buffer.write(b, off, len) }
        override fun flush() {
            val frame = buffer.toByteArray()
            buffer.reset()
            frames.add(frame)
            if (forwarding) {
                delegate.write(frame)
                delegate.flush()
            }
        }
        override fun close() { delegate.close() }
    }

    private class TamperingOutputStream(
        private val delegate: java.io.OutputStream,
        private val enabled: () -> Boolean,
        private val tamper: (ByteArray) -> ByteArray
    ) : java.io.OutputStream() {
        private val buffer = ByteArrayOutputStream()
        override fun write(b: Int) { buffer.write(b) }
        override fun write(b: ByteArray, off: Int, len: Int) { buffer.write(b, off, len) }
        override fun flush() {
            val frame = buffer.toByteArray()
            buffer.reset()
            delegate.write(if (enabled()) tamper(frame) else frame)
            delegate.flush()
        }
        override fun close() { delegate.close() }
    }

    private fun assertFalse(value: Boolean) {
        org.junit.Assert.assertFalse(value)
    }
}
