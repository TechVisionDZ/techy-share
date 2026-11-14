package com.techvisiondz.techyshare.security

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated, encrypted bidirectional channel over any reliable ordered
 * byte stream (TCP socket or Bluetooth RFCCOMM).
 *
 * Lifecycle:
 *  1. [initiator] / [responder] perform the ephemeral-ECDH handshake and
 *     exchange HELLO messages in plaintext.
 *  2. Both sides derive identical directional AES-256 keys and a SAS code.
 *  3. The [confirm] callback must return true only after the user verified
 *     that both devices display the same SAS.
 *  4. Each side sends [SecureProtocol.MSG_SECURE_CONFIRM] encrypted under its
 *     send key; the session is established only after both confirmations are
 *     received and verified.
 *  5. All subsequent messages are AES-256-GCM encrypted frames with strict
 *     per-direction sequence numbers (replay/reorder rejection) and AAD-bound
 *     metadata (protocol version, session id, message type, sequence).
 *
 * There is no plaintext fallback: [send]/[receive] only operate on encrypted
 * frames once the handshake completes.
 */
class SecureChannel private constructor(
    private val input: DataInputStream,
    private val output: DataOutputStream,
    val sessionId: String,
    private val sendKey: SecretKeySpec,
    private val recvKey: SecretKeySpec,
    private val secureRandom: SecureRandom,
    private val handshakeDeadlineMs: Long,
    private val idleTimeoutMs: Long
) {

    /** One authenticated, decrypted protocol message. */
    data class Frame(val type: Byte, val payload: ByteArray) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Frame) return false
            return type == other.type && payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int = 31 * type + payload.contentHashCode()
    }

    private var sendSeq: Long = 0L
    private var recvSeq: Long = 0L

    @Volatile
    private var closed = false

    @Volatile
    private var handshakeComplete = false

    @Volatile
    private var lastActivityMs = System.currentTimeMillis()

    private val handshakeStartMs = System.currentTimeMillis()
    private var watchdogFuture: ScheduledFuture<*>? = null

    val isClosed: Boolean get() = closed

    /**
     * Starts the liveness watchdog. Until the handshake completes, an absolute
     * deadline applies (covers peers that connect but never speak, including
     * RFCOMM sockets which have no soTimeout). Afterwards the channel is closed
     * if no frame activity is observed within [idleTimeoutMs]. Closing the
     * streams unblocks any pending read/write on either transport.
     */
    private fun startWatchdog() {
        watchdogFuture = watchdogExecutor.scheduleWithFixedDelay(
            {
                try {
                    watchdogTick()
                } catch (_: Exception) {}
            },
            WATCHDOG_INTERVAL_MS,
            WATCHDOG_INTERVAL_MS,
            TimeUnit.MILLISECONDS
        )
    }

    private fun watchdogTick() {
        if (closed) {
            watchdogFuture?.cancel(false)
            return
        }
        val now = System.currentTimeMillis()
        val expired = if (!handshakeComplete) {
            now - handshakeStartMs > handshakeDeadlineMs
        } else {
            now - lastActivityMs > idleTimeoutMs
        }
        if (expired) {
            closed = true
            try { input.close() } catch (_: Exception) {}
            try { output.close() } catch (_: Exception) {}
        }
    }

    private fun markHandshakeComplete() {
        handshakeComplete = true
        lastActivityMs = System.currentTimeMillis()
    }

    // ------------------------------------------------------------------
    // Public API (post-handshake)
    // ------------------------------------------------------------------

    /**
     * Encrypts [payload] and writes one framed message. Blocking IO — call
     * from a coroutine running on a dispatcher suitable for IO.
     */
    fun send(type: Byte, payload: ByteArray) {
        check(!closed) { "SecureChannel is closed" }
        require(payload.size <= SecureProtocol.MAX_FRAME_PAYLOAD) {
            "Frame payload too large: ${payload.size}"
        }
        val seq = sendSeq++
        val aad = aadFor(type, seq)
        val encrypted = try {
            SecurePairingCrypto.encrypt(payload, sendKey, aad)
        } catch (e: Exception) {
            throw SecureException.encryption("Failed to encrypt outbound frame", e)
        }
        val frameLength = SecureProtocol.HEADER_OVERHEAD + encrypted.cipherText.size
        try {
            output.writeInt(frameLength)
            output.writeByte(type.toInt())
            output.writeLong(seq)
            output.write(encrypted.iv)
            output.write(encrypted.cipherText)
            output.flush()
        } catch (e: IOException) {
            closed = true
            throw SecureException.transport("Failed to write secure frame", e)
        }
        lastActivityMs = System.currentTimeMillis()
    }

    /**
     * Reads, authenticates and decrypts the next frame. Enforces strict
     * sequence ordering: any duplicate, replayed, skipped or out-of-order
     * sequence terminates the channel. Blocking IO.
     */
    fun receive(): Frame {
        check(!closed) { "SecureChannel is closed" }
        val length = try {
            input.readInt()
        } catch (e: EOFException) {
            closed = true
            throw SecureException.transport("Connection closed by peer", e)
        } catch (e: IOException) {
            closed = true
            throw SecureException.transport("Transport read failure", e)
        }
        if (length < SecureProtocol.MIN_FRAME_LENGTH ||
            length > SecureProtocol.MAX_FRAME_LENGTH
        ) {
            closed = true
            throw SecureException.invalidFrame("Invalid frame length: $length")
        }
        // [u32 length] counts the bytes that follow it: type + seq + nonce + ct.
        val rest = ByteArray(length)
        try {
            input.readFully(rest)
        } catch (e: IOException) {
            closed = true
            throw SecureException.invalidFrame("Truncated secure frame", e)
        }
        val type = rest[0]
        val seq = java.nio.ByteBuffer.wrap(rest, 1, 8).long
        val nonce = rest.copyOfRange(9, 9 + SecureProtocol.NONCE_LENGTH)
        val cipherText = rest.copyOfRange(
            9 + SecureProtocol.NONCE_LENGTH,
            rest.size
        )
        if (seq != recvSeq) {
            closed = true
            throw SecureException.sequence(
                "Unexpected frame sequence: expected $recvSeq, got $seq"
            )
        }
        val aad = aadFor(type, seq)
        val plain = try {
            SecurePairingCrypto.decrypt(
                EncryptedData(nonce, cipherText),
                recvKey,
                aad
            )
        } catch (e: SecureException) {
            closed = true
            throw e
        } catch (e: Exception) {
            closed = true
            throw SecureException.authTag("Frame authentication failed", e)
        }
        recvSeq++
        lastActivityMs = System.currentTimeMillis()
        return Frame(type, plain)
    }

    fun close() {
        if (!closed) {
            closed = true
            watchdogFuture?.cancel(false)
            try { input.close() } catch (_: Exception) {}
            try { output.close() } catch (_: Exception) {}
        }
    }

    // ------------------------------------------------------------------
    // Handshake
    // ------------------------------------------------------------------

    companion object {
        private const val WATCHDOG_INTERVAL_MS = 500L

        private val watchdogExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "secure-channel-watchdog").apply { isDaemon = true }
        }

        /**
         * Closes [input]/[output] if the handshake does not finish within
         * [deadlineMs]. This covers the window before the [SecureChannel]
         * object exists (HELLO exchange), which RFCOMM sockets cannot time
         * out on their own. Returns a stopper that must be invoked once the
         * channel's own watchdog takes over.
         */
        private fun startHandshakeDeadlineWatchdog(
            input: InputStream,
            output: OutputStream,
            deadlineMs: Long
        ): () -> Unit {
            val startMs = System.currentTimeMillis()
            val ref = AtomicReference<ScheduledFuture<*>>()
            val future = watchdogExecutor.scheduleWithFixedDelay(
                {
                    if (System.currentTimeMillis() - startMs > deadlineMs) {
                        try { input.close() } catch (_: Exception) {}
                        try { output.close() } catch (_: Exception) {}
                        ref.get()?.cancel(false)
                    }
                },
                WATCHDOG_INTERVAL_MS,
                WATCHDOG_INTERVAL_MS,
                TimeUnit.MILLISECONDS
            )
            ref.set(future)
            return { future.cancel(false) }
        }

        /**
         * Runs the initiator side of the handshake. [confirm] is invoked with
         * the SAS code and must return true only after explicit user
         * verification; returning false aborts the handshake.
         *
         * [handshakeDeadlineMs] bounds the entire handshake (including user
         * confirmation); [idleTimeoutMs] closes the channel if no frame
         * activity is observed after establishment.
         */
        suspend fun initiator(
            input: InputStream,
            output: OutputStream,
            sessionId: String,
            handshakeDeadlineMs: Long = SecureProtocol.HANDSHAKE_DEADLINE_MS,
            idleTimeoutMs: Long = SecureProtocol.IDLE_TIMEOUT_MS,
            confirm: suspend (sasCode: String) -> Boolean
        ): SecureChannel {
            val stopDeadlineWatchdog = startHandshakeDeadlineWatchdog(
                input, output, handshakeDeadlineMs
            )
            try {
                return initiatorHandshake(
                    input, output, sessionId, confirm,
                    handshakeDeadlineMs, idleTimeoutMs
                )
            } finally {
                stopDeadlineWatchdog()
            }
        }

        private suspend fun initiatorHandshake(
            input: InputStream,
            output: OutputStream,
            sessionId: String,
            confirm: suspend (sasCode: String) -> Boolean,
            handshakeDeadlineMs: Long,
            idleTimeoutMs: Long
        ): SecureChannel {
            val dis = DataInputStream(input)
            val dos = DataOutputStream(output)
            val keyPair = SecurePairingCrypto.generateKeyPair()
            val nonce = SecurePairingCrypto.generateNonce()
            val helloPayload = SecureHandshake.encodeHelloPayload(
                SecureProtocol.SECURE_VERSION,
                sessionId,
                nonce,
                keyPair.public
            )
            writeHandshakeFrame(dos, SecureProtocol.HS_HELLO, helloPayload)

            val (replyType, replyPayload) = readHandshakeFrame(dis)
            if (replyType != SecureProtocol.HS_HELLO_REPLY) {
                throw SecureException.handshake(
                    "Expected HELLO_REPLY, got handshake type $replyType"
                )
            }
            val reply = SecureHandshake.parseHelloPayload(replyPayload)
            if (reply.sessionId != sessionId) {
                throw SecureException.handshake("Session id mismatch in handshake reply")
            }
            if (reply.nonce.contentEquals(nonce)) {
                throw SecureException.handshake("Duplicate handshake nonce")
            }

            val transcript = SecureHandshake.transcript(helloPayload, replyPayload)
            val keys = SecureHandshake.deriveSessionKeys(
                keyPair.private,
                reply.publicKey,
                transcript
            )
            val sas = SecureHandshake.sasCode(transcript)
            if (!confirm(sas)) {
                throw SecureException.authentication("User declined security verification")
            }

            val channel = SecureChannel(
                dis,
                dos,
                sessionId,
                keys.initiatorToResponder,
                keys.responderToInitiator,
                SecureRandom(),
                handshakeDeadlineMs,
                idleTimeoutMs
            )
            channel.startWatchdog()
            channel.exchangeConfirmation(keys.confirmToken)
            channel.markHandshakeComplete()
            return channel
        }

        /**
         * Runs the responder side of the handshake. The session id is taken
         * from the initiator's HELLO so both sides bind identical AAD.
         */
        suspend fun responder(
            input: InputStream,
            output: OutputStream,
            handshakeDeadlineMs: Long = SecureProtocol.HANDSHAKE_DEADLINE_MS,
            idleTimeoutMs: Long = SecureProtocol.IDLE_TIMEOUT_MS,
            confirm: suspend (sasCode: String) -> Boolean
        ): SecureChannel {
            val stopDeadlineWatchdog = startHandshakeDeadlineWatchdog(
                input, output, handshakeDeadlineMs
            )
            try {
                return responderHandshake(
                    input, output, confirm,
                    handshakeDeadlineMs, idleTimeoutMs
                )
            } finally {
                stopDeadlineWatchdog()
            }
        }

        private suspend fun responderHandshake(
            input: InputStream,
            output: OutputStream,
            confirm: suspend (sasCode: String) -> Boolean,
            handshakeDeadlineMs: Long,
            idleTimeoutMs: Long
        ): SecureChannel {
            val dis = DataInputStream(input)
            val dos = DataOutputStream(output)
            val (helloType, helloPayload) = readHandshakeFrame(dis)
            if (helloType != SecureProtocol.HS_HELLO) {
                throw SecureException.handshake(
                    "Expected HELLO, got handshake type $helloType"
                )
            }
            val hello = SecureHandshake.parseHelloPayload(helloPayload)

            val keyPair = SecurePairingCrypto.generateKeyPair()
            val nonce = SecurePairingCrypto.generateNonce()
            val replyPayload = SecureHandshake.encodeHelloPayload(
                SecureProtocol.SECURE_VERSION,
                hello.sessionId,
                nonce,
                keyPair.public
            )
            writeHandshakeFrame(dos, SecureProtocol.HS_HELLO_REPLY, replyPayload)

            if (hello.nonce.contentEquals(nonce)) {
                throw SecureException.handshake("Duplicate handshake nonce")
            }
            val transcript = SecureHandshake.transcript(helloPayload, replyPayload)
            val keys = SecureHandshake.deriveSessionKeys(
                keyPair.private,
                hello.publicKey,
                transcript
            )
            val sas = SecureHandshake.sasCode(transcript)
            if (!confirm(sas)) {
                throw SecureException.authentication("User declined security verification")
            }

            val channel = SecureChannel(
                dis,
                dos,
                hello.sessionId,
                keys.responderToInitiator,
                keys.initiatorToResponder,
                SecureRandom(),
                handshakeDeadlineMs,
                idleTimeoutMs
            )
            channel.startWatchdog()
            channel.exchangeConfirmation(keys.confirmToken)
            channel.markHandshakeComplete()
            return channel
        }

        private fun writeHandshakeFrame(
            dos: DataOutputStream,
            type: Byte,
            payload: ByteArray
        ) {
            require(payload.size <= SecureProtocol.MAX_HANDSHAKE_PAYLOAD) {
                "Handshake payload too large"
            }
            dos.writeInt(payload.size)
            dos.writeByte(type.toInt())
            dos.write(payload)
            dos.flush()
        }

        private fun readHandshakeFrame(dis: DataInputStream): Pair<Byte, ByteArray> {
            val length = try {
                dis.readInt()
            } catch (e: EOFException) {
                throw SecureException.transport("Connection closed during handshake", e)
            } catch (e: IOException) {
                throw SecureException.transport("Handshake read failure", e)
            }
            if (length <= 0 || length > SecureProtocol.MAX_HANDSHAKE_PAYLOAD) {
                throw SecureException.invalidFrame("Invalid handshake frame length: $length")
            }
            val type = try {
                dis.readByte()
            } catch (e: IOException) {
                throw SecureException.invalidFrame("Truncated handshake frame", e)
            }
            val payload = ByteArray(length)
            try {
                dis.readFully(payload)
            } catch (e: IOException) {
                throw SecureException.invalidFrame("Truncated handshake payload", e)
            }
            return type to payload
        }
    }

    /**
     * Sends the confirmation token encrypted under this side's send key and
     * waits for the peer's confirmation. Both sides run this concurrently on
     * their own full-duplex stream, so neither can deadlock the other.
     */
    private fun exchangeConfirmation(confirmToken: ByteArray) {
        send(SecureProtocol.MSG_SECURE_CONFIRM, confirmToken)
        val frame = receive()
        if (frame.type != SecureProtocol.MSG_SECURE_CONFIRM ||
            frame.payload.size != SecureProtocol.CONFIRM_TOKEN_LENGTH ||
            !SecureHandshake.tokensMatch(confirmToken, frame.payload)
        ) {
            throw SecureException.authentication("Peer confirmation token mismatch")
        }
    }

    private fun aadFor(type: Byte, seq: Long): ByteArray {
        val sessionIdBytes = sessionId.toByteArray(Charsets.UTF_8)
        val out = java.io.ByteArrayOutputStream()
        DataOutputStream(out).use { dos ->
            dos.writeByte(SecureProtocol.SECURE_VERSION.toInt())
            dos.writeShort(sessionIdBytes.size)
            dos.write(sessionIdBytes)
            dos.writeByte(type.toInt())
            dos.writeLong(seq)
        }
        return out.toByteArray()
    }

    init {
        require(
            sessionId.toByteArray(Charsets.UTF_8).size <= SecureProtocol.MAX_SESSION_ID_LENGTH
        ) { "Session id too long" }
    }
}
