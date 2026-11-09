package com.techvisiondz.techyshare.connectivity.transport

import com.techvisiondz.techyshare.domain.model.ConnectionType
import java.io.InputStream
import java.io.OutputStream

/**
 * Interface representing a direct offline communication channel.
 */
interface TransportChannel {
    val transportType: ConnectionType
    val isConnected: Boolean

    suspend fun openSession(): Boolean
    suspend fun getInputStream(): InputStream
    suspend fun getOutputStream(): OutputStream
    suspend fun closeSession()
}
