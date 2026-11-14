package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.security.SecureChannel
import com.techvisiondz.techyshare.security.SecureException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.PipedInputStream
import java.io.PipedOutputStream

/**
 * Phase 18 reliability tests for [SecureChannel]'s liveness watchdog:
 * handshake deadlines, post-handshake idle timeouts and close semantics.
 * These cover the RFCOMM case where the socket itself has no soTimeout.
 */
class SecureChannelReliabilityTest {

    private class Pipe(val input: PipedInputStream, val output: PipedOutputStream)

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
        idleTimeoutMs: Long,
        handshakeDeadlineMs: Long = 30_000
    ): Pair<SecureChannel, SecureChannel> {
        val scope = CoroutineScope(Dispatchers.IO)
        val iDeferred = scope.async {
            SecureChannel.initiator(
                initiator.input, initiator.output, "reliability-session",
                confirm = { true },
                handshakeDeadlineMs = handshakeDeadlineMs,
                idleTimeoutMs = idleTimeoutMs
            )
        }
        val rDeferred = scope.async {
            SecureChannel.responder(
                responder.input, responder.output,
                confirm = { true },
                handshakeDeadlineMs = handshakeDeadlineMs,
                idleTimeoutMs = idleTimeoutMs
            )
        }
        return iDeferred.await() to rDeferred.await()
    }

    @Test
    fun `idle timeout closes channel when peer goes silent`() = runBlocking {
        val (a, b) = pipePair()
        val (chanA, chanB) = handshake(a, b, idleTimeoutMs = 400)
        assertTrue(!chanA.isClosed && !chanB.isClosed)

        // No frames for longer than the idle timeout: the watchdog must
        // close both ends so blocked readers/writers cannot hang forever.
        delay(1_500)
        assertTrue("initiator channel should be closed by watchdog", chanA.isClosed)
        assertTrue("responder channel should be closed by watchdog", chanB.isClosed)

        try {
            chanA.receive()
            fail("receive on watchdog-closed channel must fail")
        } catch (e: Exception) {
            // IllegalStateException (already closed) or SecureException
            // (unblocked read failure) are both acceptable terminal signals.
        }
    }

    @Test
    fun `active traffic keeps channel alive past idle window`() = runBlocking {
        val (a, b) = pipePair()
        val (chanA, chanB) = handshake(a, b, idleTimeoutMs = 600)

        // Frames every ~150ms keep lastActivity fresh well beyond one
        // idle-timeout window.
        repeat(10) {
            chanA.send(0x01, byteArrayOf(1, 2, 3))
            chanB.receive()
            delay(150)
        }
        assertTrue(!chanA.isClosed)
        assertTrue(!chanB.isClosed)
        chanA.close()
        chanB.close()
    }

    @Test
    fun `handshake deadline aborts peer that connects but never speaks`() = runBlocking {
        // Real localhost sockets: unlike PipedInputStream, closing a socket
        // stream reliably unblocks a pending read — the same semantics as
        // TCP and RFCOMM transports.
        val server = java.net.ServerSocket(0)
        val peer = java.net.Socket("127.0.0.1", server.localPort)
        val serverSide = server.accept()

        // The peer connects then never writes a HELLO frame — simulating a
        // Bluetooth peer that accepted the RFCOMM connection then stalled.
        val responderDeferred = CoroutineScope(Dispatchers.IO).async {
            SecureChannel.responder(
                serverSide.getInputStream(), serverSide.getOutputStream(),
                confirm = { true },
                handshakeDeadlineMs = 600,
                idleTimeoutMs = 5_000
            )
        }

        try {
            withTimeout(10_000) { responderDeferred.await() }
            fail("responder handshake should have timed out")
        } catch (e: SecureException) {
            // expected: transport failure once the deadline watchdog closes the socket
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            fail("responder did not time out")
        } finally {
            runCatching { peer.close() }
            runCatching { serverSide.close() }
            runCatching { server.close() }
        }
    }

    @Test
    fun `close unblocks a pending receive`() = runBlocking {
        val (a, b) = pipePair()
        val (chanA, chanB) = handshake(a, b, idleTimeoutMs = 60_000)

        val receiveDeferred = CoroutineScope(Dispatchers.IO).async {
            runCatching { chanB.receive() }
        }
        delay(200) // let the receive block on the pipe
        chanA.close()

        val result = withTimeout(10_000) { receiveDeferred.await() }
        assertTrue("receive should fail after peer close", result.isFailure)
        chanB.close()
    }
}
