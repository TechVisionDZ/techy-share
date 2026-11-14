package com.techvisiondz.techyshare.data.repository

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.model.TransferRecord
import com.techvisiondz.techyshare.domain.model.TransferStatus
import com.techvisiondz.techyshare.domain.repository.TransferHistoryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread

class SqliteTransferHistoryRepository(context: Context) : TransferHistoryRepository, SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    private val dbHelper = this
    private val _history = MutableStateFlow<List<TransferRecord>>(emptyList())

    init {
        // Initial load touches disk; never run it on the main thread.
        thread(isDaemon = true, name = "history-db-init") { reloadHistory() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_NAME (
                id TEXT PRIMARY KEY,
                file_name TEXT NOT NULL,
                file_size INTEGER NOT NULL,
                is_incoming INTEGER NOT NULL,
                status TEXT NOT NULL,
                timestamp INTEGER NOT NULL,
                peer_device_name TEXT NOT NULL,
                connection_type TEXT NOT NULL
            )
            """
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_NAME")
        onCreate(db)
    }

    override fun getHistory(): Flow<List<TransferRecord>> = _history.asStateFlow()

    override suspend fun addRecord(record: TransferRecord) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        val values = ContentValues().apply {
            put("id", record.id)
            put("file_name", record.fileName)
            put("file_size", record.fileSize)
            put("is_incoming", if (record.isIncoming) 1 else 0)
            put("status", record.status.name)
            put("timestamp", record.timestamp)
            put("peer_device_name", record.peerDeviceName)
            put("connection_type", record.connectionType.name)
        }
        db.insertWithOnConflict(TABLE_NAME, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        reloadHistory()
    }

    override suspend fun clearHistory() = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.delete(TABLE_NAME, null, null)
        reloadHistory()
    }

    override suspend fun deleteRecord(id: String) = withContext(Dispatchers.IO) {
        val db = dbHelper.writableDatabase
        db.delete(TABLE_NAME, "id = ?", arrayOf(id))
        reloadHistory()
    }

    private fun reloadHistory() {
        val list = mutableListOf<TransferRecord>()
        try {
            val db = dbHelper.readableDatabase
            db.query(TABLE_NAME, null, null, null, null, null, "timestamp DESC").use { cursor ->
                val idIdx = cursor.getColumnIndex("id")
                val nameIdx = cursor.getColumnIndex("file_name")
                val sizeIdx = cursor.getColumnIndex("file_size")
                val incomingIdx = cursor.getColumnIndex("is_incoming")
                val statusIdx = cursor.getColumnIndex("status")
                val timeIdx = cursor.getColumnIndex("timestamp")
                val peerIdx = cursor.getColumnIndex("peer_device_name")
                val connIdx = cursor.getColumnIndex("connection_type")

                while (cursor.moveToNext()) {
                    list.add(
                        TransferRecord(
                            id = cursor.getString(idIdx),
                            fileName = cursor.getString(nameIdx),
                            fileSize = cursor.getLong(sizeIdx),
                            isIncoming = cursor.getInt(incomingIdx) == 1,
                            status = try { TransferStatus.valueOf(cursor.getString(statusIdx)) } catch (_: Exception) { TransferStatus.COMPLETED },
                            timestamp = cursor.getLong(timeIdx),
                            peerDeviceName = cursor.getString(peerIdx),
                            connectionType = try { ConnectionType.valueOf(cursor.getString(connIdx)) } catch (_: Exception) { ConnectionType.WIFI_DIRECT }
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        _history.value = list
    }

    companion object {
        private const val DATABASE_NAME = "techy_share_history.db"
        private const val DATABASE_VERSION = 1
        private const val TABLE_NAME = "transfer_history"
    }
}
