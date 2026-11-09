package com.techvisiondz.techyshare.data.repository

import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.model.TransferRecord
import com.techvisiondz.techyshare.domain.model.TransferStatus
import com.techvisiondz.techyshare.domain.repository.TransferHistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class InMemoryTransferHistoryRepository : TransferHistoryRepository {

    private val sampleRecords = listOf(
        TransferRecord(
            id = "1",
            fileName = "Project_Presentation.pdf",
            fileSize = 14_500_000L,
            isIncoming = false,
            status = TransferStatus.COMPLETED,
            timestamp = System.currentTimeMillis() - 3600_000,
            peerDeviceName = "Galaxy S24 Ultra",
            connectionType = ConnectionType.WIFI_DIRECT
        ),
        TransferRecord(
            id = "2",
            fileName = "TechyShare_Release.apk",
            fileSize = 28_300_000L,
            isIncoming = true,
            status = TransferStatus.COMPLETED,
            timestamp = System.currentTimeMillis() - 7200_000,
            peerDeviceName = "Pixel 8 Pro",
            connectionType = ConnectionType.WIFI_DIRECT
        ),
        TransferRecord(
            id = "3",
            fileName = "Vacation_Photo_01.jpg",
            fileSize = 4_200_000L,
            isIncoming = false,
            status = TransferStatus.COMPLETED,
            timestamp = System.currentTimeMillis() - 14400_000,
            peerDeviceName = "Redmi Note 13",
            connectionType = ConnectionType.BLUETOOTH
        )
    )

    private val _history = MutableStateFlow(sampleRecords)

    override fun getHistory(): Flow<List<TransferRecord>> = _history.asStateFlow()

    override suspend fun addRecord(record: TransferRecord) {
        _history.update { listOf(record) + it }
    }

    override suspend fun clearHistory() {
        _history.value = emptyList()
    }

    override suspend fun deleteRecord(id: String) {
        _history.update { list -> list.filterNot { it.id == id } }
    }
}
