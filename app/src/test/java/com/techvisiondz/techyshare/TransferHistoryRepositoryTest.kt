package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.data.repository.InMemoryTransferHistoryRepository
import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.model.TransferRecord
import com.techvisiondz.techyshare.domain.model.TransferStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TransferHistoryRepositoryTest {

    private lateinit var repository: InMemoryTransferHistoryRepository

    @Before
    fun setup() {
        repository = InMemoryTransferHistoryRepository()
    }

    @Test
    fun getHistory_returnsInitialSampleRecords() = runTest {
        val history = repository.getHistory().first()
        assertTrue(history.isNotEmpty())
        assertEquals(3, history.size)
    }

    @Test
    fun addRecord_addsNewRecordToTop() = runTest {
        val newRecord = TransferRecord(
            id = "new_1",
            fileName = "Document.docx",
            fileSize = 500_000L,
            isIncoming = true,
            status = TransferStatus.COMPLETED,
            timestamp = System.currentTimeMillis(),
            peerDeviceName = "Test Peer",
            connectionType = ConnectionType.WIFI_DIRECT
        )

        repository.addRecord(newRecord)

        val history = repository.getHistory().first()
        assertEquals(4, history.size)
        assertEquals("new_1", history.first().id)
    }

    @Test
    fun clearHistory_removesAllRecords() = runTest {
        repository.clearHistory()
        val history = repository.getHistory().first()
        assertTrue(history.isEmpty())
    }
}
