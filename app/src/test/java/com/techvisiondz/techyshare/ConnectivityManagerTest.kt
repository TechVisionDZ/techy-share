package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.data.connectivity.FakeConnectivityManager
import com.techvisiondz.techyshare.domain.model.ConnectionStatus
import com.techvisiondz.techyshare.domain.model.PeerDevice
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ConnectivityManagerTest {

    private lateinit var connectivityManager: FakeConnectivityManager

    @Before
    fun setup() {
        connectivityManager = FakeConnectivityManager()
    }

    @Test
    fun initialStatus_isDisconnected() = runTest {
        val state = connectivityManager.state.first()
        assertEquals(ConnectionStatus.Disconnected, state.status)
        assertTrue(state.discoveredPeers.isEmpty())
    }

    @Test
    fun startDiscovery_updatesStatusToDiscoveringAndPopulatesPeers() = runTest {
        connectivityManager.startDiscovery()
        val state = connectivityManager.state.first()
        assertEquals(ConnectionStatus.Discovering, state.status)
        assertEquals(3, state.discoveredPeers.size)
    }

    @Test
    fun connectToDevice_updatesStatusToConnected() = runTest {
        val testPeer = PeerDevice("10", "Target Device", "192.168.49.50")
        connectivityManager.connectToDevice(testPeer)

        val state = connectivityManager.state.first()
        assertTrue(state.status is ConnectionStatus.Connected)
        val connectedStatus = state.status as ConnectionStatus.Connected
        assertEquals("Target Device", connectedStatus.peer.name)
    }

    @Test
    fun startReceivingMode_updatesStatusToDiscovering() = runTest {
        connectivityManager.startReceivingMode()
        val state = connectivityManager.state.first()
        assertEquals(ConnectionStatus.Discovering, state.status)
        assertEquals(com.techvisiondz.techyshare.domain.model.ConnectionType.WIFI_DIRECT, state.activeTransport)
    }

    @Test
    fun stopReceivingMode_resetsStatusToDisconnected() = runTest {
        connectivityManager.startReceivingMode()
        connectivityManager.stopReceivingMode()
        val state = connectivityManager.state.first()
        assertEquals(ConnectionStatus.Disconnected, state.status)
    }
}
