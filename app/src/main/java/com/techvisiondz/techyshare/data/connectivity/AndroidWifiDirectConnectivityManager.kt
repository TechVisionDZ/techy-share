package com.techvisiondz.techyshare.data.connectivity

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import com.techvisiondz.techyshare.R
import com.techvisiondz.techyshare.connectivity.ConnectivityManager
import com.techvisiondz.techyshare.connectivity.model.ConnectivityState
import com.techvisiondz.techyshare.domain.model.ConnectionStatus
import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.model.PeerDevice
import com.techvisiondz.techyshare.permissions.PermissionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class AndroidWifiDirectConnectivityManager(
    private val context: Context
) : ConnectivityManager {

    private val wifiP2pManager: WifiP2pManager? =
        context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager

    private var channel: WifiP2pManager.Channel? = null
    private var isReceiverRegistered = false

    private val _state = MutableStateFlow(ConnectivityState())
    override val state: StateFlow<ConnectivityState> = _state.asStateFlow()

    private val intentFilter = IntentFilter().apply {
        addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
    }

    private val wifiP2pReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val stateExtra = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    val isEnabled = stateExtra == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    _state.update {
                        it.copy(
                            isWifiDirectAvailable = isEnabled,
                            status = if (!isEnabled) ConnectionStatus.Error("Wi-Fi Direct is disabled") else it.status
                        )
                    }
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (channel != null && PermissionManager.hasRequiredWifiPermissions(context)) {
                        wifiP2pManager?.requestPeers(channel) { peerList ->
                            val domainPeers = peerList.deviceList.map { device ->
                                mapWifiP2pDeviceToDomain(device)
                            }
                            _state.update { it.copy(discoveredPeers = domainPeers) }
                        }
                    }
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    if (channel != null) {
                        @Suppress("DEPRECATION")
                        val networkInfo = intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)
                        if (networkInfo?.isConnected == true) {
                            wifiP2pManager?.requestConnectionInfo(channel) { info ->
                                handleConnectionInfoAvailable(info)
                            }
                        } else {
                            if (_state.value.status is ConnectionStatus.Connected ||
                                _state.value.status is ConnectionStatus.Connecting
                            ) {
                                _state.update { it.copy(status = ConnectionStatus.Disconnected) }
                            }
                        }
                    }
                }

                WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION -> {
                    // Local device state updated
                }
            }
        }
    }

    init {
        initializeChannel()
        registerReceiver()
    }

    private fun initializeChannel() {
        if (wifiP2pManager != null) {
            channel = wifiP2pManager.initialize(context, context.mainLooper) {
                // Channel disconnected
                _state.update { it.copy(status = ConnectionStatus.Error("Wi-Fi Direct Channel Disconnected")) }
            }
        } else {
            _state.update {
                it.copy(
                    isWifiDirectAvailable = false,
                    status = ConnectionStatus.Error("Wi-Fi Direct Hardware Unsupported")
                )
            }
        }
    }

    private fun registerReceiver() {
        if (!isReceiverRegistered) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(
                    wifiP2pReceiver,
                    intentFilter,
                    Context.RECEIVER_NOT_EXPORTED
                )
            } else {
                context.registerReceiver(wifiP2pReceiver, intentFilter)
            }
            isReceiverRegistered = true
        }
    }

    fun unregisterReceiver() {
        if (isReceiverRegistered) {
            try {
                context.unregisterReceiver(wifiP2pReceiver)
            } catch (e: Exception) {
                // Already unregistered
            }
            isReceiverRegistered = false
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun startDiscovery() {
        if (!PermissionManager.hasRequiredWifiPermissions(context)) {
            _state.update { it.copy(status = ConnectionStatus.Error("Missing Wi-Fi Direct permissions", R.string.error_permission_missing)) }
            return
        }

        if (wifiP2pManager == null || channel == null) {
            _state.update { it.copy(status = ConnectionStatus.Error("Wi-Fi Direct Hardware Unavailable", R.string.error_wifi_unsupported)) }
            return
        }

        _state.update { it.copy(status = ConnectionStatus.Discovering) }

        wifiP2pManager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                // Peer discovery initiated successfully
            }

            override fun onFailure(reasonCode: Int) {
                val errorMsg = mapReasonCodeToText(reasonCode)
                _state.update { it.copy(status = ConnectionStatus.Error(errorMsg)) }
            }
        })
    }

    override suspend fun stopDiscovery() {
        if (wifiP2pManager != null && channel != null) {
            wifiP2pManager.stopPeerDiscovery(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _state.update {
                        if (it.status is ConnectionStatus.Discovering) {
                            it.copy(status = ConnectionStatus.Disconnected)
                        } else it
                    }
                }

                override fun onFailure(reason: Int) {}
            })
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connectToDevice(peer: PeerDevice) {
        if (!PermissionManager.hasRequiredWifiPermissions(context)) {
            _state.update { it.copy(status = ConnectionStatus.Error("Missing Wi-Fi Direct permissions", R.string.error_permission_missing)) }
            return
        }

        if (wifiP2pManager == null || channel == null) {
            _state.update { it.copy(status = ConnectionStatus.Error("Wi-Fi Direct Hardware Unavailable", R.string.error_wifi_unsupported)) }
            return
        }

        val config = WifiP2pConfig().apply {
            deviceAddress = peer.address
            wps.setup = WpsInfo.PBC
        }

        _state.update { it.copy(status = ConnectionStatus.Connecting(peer.name)) }

        wifiP2pManager.connect(channel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                // Connection request submitted
            }

            override fun onFailure(reasonCode: Int) {
                val errorMsg = mapReasonCodeToText(reasonCode)
                _state.update { it.copy(status = ConnectionStatus.Error("Connection to ${peer.name} failed: $errorMsg")) }
            }
        })
    }

    override suspend fun disconnect() {
        if (wifiP2pManager != null && channel != null) {
            wifiP2pManager.removeGroup(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _state.update { it.copy(status = ConnectionStatus.Disconnected) }
                }

                override fun onFailure(reason: Int) {
                    wifiP2pManager.cancelConnect(channel, null)
                    _state.update { it.copy(status = ConnectionStatus.Disconnected) }
                }
            })
        }
    }

    override suspend fun startReceivingMode() {
        startDiscovery()
    }

    override suspend fun stopReceivingMode() {
        stopDiscovery()
        disconnect()
    }

    private fun handleConnectionInfoAvailable(info: WifiP2pInfo) {
        val groupOwnerIp = info.groupOwnerAddress?.hostAddress ?: ""
        val isGroupOwner = info.isGroupOwner

        val connectedPeer = _state.value.discoveredPeers.firstOrNull { it.isAvailable }
            ?: PeerDevice(
                id = "p2p_connected",
                name = if (isGroupOwner) "Connected Client Device" else "Group Owner ($groupOwnerIp)",
                address = groupOwnerIp,
                deviceType = "Android Device",
                connectionType = ConnectionType.WIFI_DIRECT
            )

        _state.update {
            it.copy(
                status = ConnectionStatus.Connected(
                    peer = connectedPeer,
                    transport = ConnectionType.WIFI_DIRECT,
                    isGroupOwner = isGroupOwner,
                    groupOwnerAddress = groupOwnerIp
                )
            )
        }
    }

    private fun mapWifiP2pDeviceToDomain(device: WifiP2pDevice): PeerDevice {
        val name = if (device.deviceName.isNotBlank()) {
            device.deviceName
        } else {
            "Android Device (${device.deviceAddress.takeLast(4)})"
        }

        return PeerDevice(
            id = device.deviceAddress,
            name = name,
            address = device.deviceAddress,
            deviceType = mapPrimaryDeviceType(device.primaryDeviceType),
            connectionType = ConnectionType.WIFI_DIRECT,
            signalStrength = 100,
            isAvailable = device.status == WifiP2pDevice.AVAILABLE
        )
    }

    private fun mapPrimaryDeviceType(primaryDeviceType: String?): String {
        if (primaryDeviceType == null) return "Android Device"
        return when {
            primaryDeviceType.startsWith("1-") -> "Computer"
            primaryDeviceType.startsWith("10-") -> "Smartphone"
            primaryDeviceType.startsWith("11-") -> "Tablet"
            else -> "Android Device"
        }
    }

    private fun mapReasonCodeToText(reasonCode: Int): String {
        return when (reasonCode) {
            WifiP2pManager.P2P_UNSUPPORTED -> "Wi-Fi Direct is unsupported on this device"
            WifiP2pManager.BUSY -> "Wi-Fi Direct framework is busy"
            WifiP2pManager.ERROR -> "Internal error"
            else -> "Error code $reasonCode"
        }
    }
}
