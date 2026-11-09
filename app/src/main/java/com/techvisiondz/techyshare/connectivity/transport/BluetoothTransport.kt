package com.techvisiondz.techyshare.connectivity.transport

import com.techvisiondz.techyshare.domain.model.ConnectionType
import java.io.InputStream
import java.io.OutputStream

class BluetoothTransport : TransportChannel {
    override val transportType: ConnectionType = ConnectionType.BLUETOOTH
    override var isConnected: Boolean = false
        private set

    override suspend fun openSession(): Boolean {
        isConnected = true
        return true
    }

    override suspend fun getInputStream(): InputStream {
        check(isConnected) { "Bluetooth RFCOMM session not open" }
        return object : InputStream() {
            override fun read(): Int = -1
        }
    }

    override suspend fun getOutputStream(): OutputStream {
        check(isConnected) { "Bluetooth RFCOMM session not open" }
        return object : OutputStream() {
            override fun write(b: Int) {}
        }
    }

    override suspend fun closeSession() {
        isConnected = false
    }
}
