package com.techvisiondz.techyshare.domain.repository

import com.techvisiondz.techyshare.domain.model.TransferRecord
import kotlinx.coroutines.flow.Flow

interface TransferHistoryRepository {
    fun getHistory(): Flow<List<TransferRecord>>
    suspend fun addRecord(record: TransferRecord)
    suspend fun clearHistory()
    suspend fun deleteRecord(id: String)
}
