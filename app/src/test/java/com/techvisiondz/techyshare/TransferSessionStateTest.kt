package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.model.FileItem
import com.techvisiondz.techyshare.domain.model.PeerDevice
import com.techvisiondz.techyshare.domain.model.TransferStatus
import com.techvisiondz.techyshare.filetransfer.engine.RealTransferSession
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Phase 18 state-machine tests: terminal states must be final so late
 * callbacks, duplicate events and cancel/complete races cannot corrupt the
 * user-visible transfer state.
 */
class TransferSessionStateTest {

    private fun session() = RealTransferSession(
        sessionId = "session-1",
        peerDevice = PeerDevice(
            id = "peer-1",
            name = "Peer",
            address = "192.168.49.1",
            connectionType = ConnectionType.WIFI_DIRECT
        ),
        currentFile = FileItem("f1", "a.txt", "content://x", 10, "text/plain"),
        isIncoming = false
    )

    private suspend fun statusOf(s: RealTransferSession) = s.status.first()

    @Test
    fun `normal transitions reach terminal completed`() = runBlocking {
        val s = session()
        assertEquals(TransferStatus.PENDING, statusOf(s))
        s.updateStatus(TransferStatus.CONNECTING)
        s.updateStatus(TransferStatus.IN_PROGRESS)
        s.updateStatus(TransferStatus.COMPLETED)
        assertEquals(TransferStatus.COMPLETED, statusOf(s))
    }

    @Test
    fun `completed cannot be overwritten by late failure`() = runBlocking {
        val s = session()
        s.updateStatus(TransferStatus.COMPLETED)
        s.updateStatus(TransferStatus.FAILED)
        s.updateStatus(TransferStatus.CANCELLED)
        assertEquals(TransferStatus.COMPLETED, statusOf(s))
    }

    @Test
    fun `cancelled cannot be resurrected by late completion`() = runBlocking {
        val s = session()
        s.cancel()
        s.updateStatus(TransferStatus.IN_PROGRESS)
        s.updateStatus(TransferStatus.COMPLETED)
        assertEquals(TransferStatus.CANCELLED, statusOf(s))
    }

    @Test
    fun `failed is terminal`() = runBlocking {
        val s = session()
        s.updateStatus(TransferStatus.FAILED)
        s.updateStatus(TransferStatus.COMPLETED)
        s.cancel()
        assertEquals(TransferStatus.FAILED, statusOf(s))
    }

    @Test
    fun `cancel is idempotent and terminal-safe`() = runBlocking {
        val s = session()
        s.cancel()
        s.cancel()
        assertEquals(TransferStatus.CANCELLED, statusOf(s))
        s.updateStatus(TransferStatus.COMPLETED)
        assertEquals(TransferStatus.CANCELLED, statusOf(s))
    }

    @Test
    fun `cancel after completed does not downgrade`() = runBlocking {
        val s = session()
        s.updateStatus(TransferStatus.COMPLETED)
        s.cancel()
        assertEquals(TransferStatus.COMPLETED, statusOf(s))
    }
}
