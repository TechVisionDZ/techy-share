package com.techvisiondz.techyshare.data.connectivity

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.WpsInfo
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.techvisiondz.techyshare.R
import com.techvisiondz.techyshare.connectivity.ConnectivityManager
import com.techvisiondz.techyshare.connectivity.model.ConnectivityState
import com.techvisiondz.techyshare.domain.model.ConnectionStatus
import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.model.PeerDevice
import com.techvisiondz.techyshare.permissions.PermissionEnvironment
import com.techvisiondz.techyshare.permissions.PermissionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class AndroidDualConnectivityManager(
    private val context: Context
) : ConnectivityManager {

    companion object {
        private const val TAG = "TechyShare_Connectivity"
        private const val CONNECT_TIMEOUT_MS = 30_000L
    }

    private val wifiP2pManager: WifiP2pManager? =
        context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null

    @Suppress("DEPRECATION")
    private val bluetoothAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()

    private var isReceiverRegistered = false

    private val mainHandler = Handler(Looper.getMainLooper())

    /** MAC of the peer a Wi-Fi Direct connect() attempt targets, if any. */
    private var pendingConnectMac: String? = null

    /** Fails a connect attempt that neither succeeds nor reports failure. */
    private val connectTimeoutRunnable = Runnable {
        if (_state.value.status is ConnectionStatus.Connecting) {
            Log.w(TAG, "Wi-Fi Direct connect timed out for $pendingConnectMac")
            pendingConnectMac = null
            _state.update {
                it.copy(
                    status = ConnectionStatus.Error(
                        "Wi-Fi Direct connection timed out",
                        R.string.error_connection_timeout
                    )
                )
            }
        }
    }

    private val _state = MutableStateFlow(ConnectivityState())
    override val state: StateFlow<ConnectivityState> = _state.asStateFlow()

    private val wifiPeers = mutableMapOf<String, PeerDevice>()
    private val btPeers = mutableMapOf<String, PeerDevice>()

    private val intentFilter = IntentFilter().apply {
        addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        addAction(BluetoothDevice.ACTION_FOUND)
        addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
        addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
    }

    private val dualReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action
            Log.d(TAG, "Broadcast received: $action (SDK: ${Build.VERSION.SDK_INT}, Device: ${Build.MODEL})")
            when (action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val stateExtra = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    val isEnabled = stateExtra == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    Log.d(TAG, "WIFI_P2P_STATE_CHANGED: enabled = $isEnabled")
                    _state.update { it.copy(isWifiDirectAvailable = isEnabled) }
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    Log.d(TAG, "WIFI_P2P_PEERS_CHANGED broadcast received")
                    if (channel != null && PermissionManager.hasRequiredWifiPermissions(context)) {
                        wifiP2pManager?.requestPeers(channel) { peerList ->
                            val count = peerList.deviceList.size
                            Log.d(TAG, "requestPeers returned $count Wi-Fi P2P peers")
                            wifiPeers.clear()
                            peerList.deviceList.forEach { device ->
                                val peer = mapWifiP2pDeviceToDomain(device)
                                wifiPeers[peer.id] = peer
                                Log.d(TAG, "Wi-Fi Peer: ${peer.name} (${peer.address}), available=${peer.isAvailable}")
                            }
                            updateCombinedPeers()
                        }
                    } else {
                        Log.w(TAG, "WIFI_P2P_PEERS_CHANGED ignored: channel null or missing permissions")
                    }
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    if (channel != null) {
                        @Suppress("DEPRECATION")
                        val networkInfo = intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)
                        Log.d(TAG, "WIFI_P2P_CONNECTION_CHANGED: isConnected = ${networkInfo?.isConnected}")
                        if (networkInfo?.isConnected == true) {
                            wifiP2pManager?.requestConnectionInfo(channel) { info ->
                                handleWifiConnectionInfoAvailable(info)
                            }
                        } else {
                            if (_state.value.status is ConnectionStatus.Connected) {
                                _state.update { it.copy(status = ConnectionStatus.Disconnected) }
                            }
                        }
                    }
                }

                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val btState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    val isBtEnabled = btState == BluetoothAdapter.STATE_ON
                    Log.d(TAG, "Bluetooth state changed: enabled = $isBtEnabled")
                    _state.update { it.copy(isBluetoothAvailable = isBtEnabled) }
                }

                BluetoothDevice.ACTION_FOUND -> {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                    if (device != null) {
                        val name = if (device.name.isNullOrBlank()) device.address else device.name
                        Log.d(TAG, "Bluetooth ACTION_FOUND: $name (${device.address})")
                        val peer = PeerDevice(
                            id = device.address,
                            name = name,
                            address = device.address,
                            deviceType = "Bluetooth Device",
                            connectionType = ConnectionType.BLUETOOTH,
                            signalStrength = 80,
                            isAvailable = true
                        )
                        btPeers[peer.id] = peer
                        updateCombinedPeers()
                    }
                }

                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    Log.d(TAG, "Bluetooth discovery started")
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    Log.d(TAG, "Bluetooth discovery finished")
                }
            }
        }
    }

    init {
        Log.i(TAG, "Initializing AndroidDualConnectivityManager on Model: ${Build.MODEL}, SDK: ${Build.VERSION.SDK_INT}")
        initializeWifiChannel()
        registerReceiver()
        loadPairedBluetoothDevices()
    }

    private fun initializeWifiChannel() {
        if (wifiP2pManager != null) {
            channel = wifiP2pManager.initialize(context, context.mainLooper) {
                Log.e(TAG, "Wi-Fi Direct channel disconnected!")
                _state.update { it.copy(status = ConnectionStatus.Error("Wi-Fi Direct Channel Disconnected")) }
            }
            Log.d(TAG, "WifiP2pManager initialized successfully")
        } else {
            Log.e(TAG, "WifiP2pManager is null (Hardware unsupported)")
            _state.update { it.copy(isWifiDirectAvailable = false) }
        }
        val btEnabled = bluetoothAdapter?.isEnabled == true
        Log.d(TAG, "Bluetooth adapter available: ${bluetoothAdapter != null}, enabled: $btEnabled")
        _state.update { it.copy(isBluetoothAvailable = btEnabled) }
    }

    @SuppressLint("MissingPermission")
    private fun loadPairedBluetoothDevices() {
        val connectPermissionAvailable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PermissionManager.hasPermission(context, android.Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            // BLUETOOTH is an install-time permission below Android 12.
            bluetoothAdapter != null
        }
        if (bluetoothAdapter != null && connectPermissionAvailable) {
            try {
                val paired = bluetoothAdapter.bondedDevices
                Log.d(TAG, "Loaded ${paired?.size ?: 0} paired Bluetooth devices")
                paired?.forEach { device ->
                    val name = if (device.name.isNullOrBlank()) device.address else device.name
                    val peer = PeerDevice(
                        id = device.address,
                        name = "$name (Paired)",
                        address = device.address,
                        deviceType = "Bluetooth Device",
                        connectionType = ConnectionType.BLUETOOTH,
                        signalStrength = 100,
                        isAvailable = true
                    )
                    btPeers[peer.id] = peer
                }
                updateCombinedPeers()
            } catch (e: Exception) {
                Log.e(TAG, "Error loading paired bluetooth devices", e)
            }
        } else {
            Log.w(TAG, "Bluetooth adapter null or missing BLUETOOTH_CONNECT permission for paired devices")
        }
    }

    private fun registerReceiver() {
        if (!isReceiverRegistered) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.registerReceiver(dualReceiver, intentFilter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    context.registerReceiver(dualReceiver, intentFilter)
                }
                isReceiverRegistered = true
                Log.d(TAG, "BroadcastReceiver registered successfully")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to register BroadcastReceiver", e)
            }
        }
    }

    fun unregisterReceiver() {
        mainHandler.removeCallbacks(connectTimeoutRunnable)
        pendingConnectMac = null
        if (isReceiverRegistered) {
            try {
                context.unregisterReceiver(dualReceiver)
                Log.d(TAG, "BroadcastReceiver unregistered successfully")
            } catch (e: Exception) {
                Log.e(TAG, "Error unregistering BroadcastReceiver", e)
            }
            isReceiverRegistered = false
        }
    }

    private fun updateCombinedPeers() {
        val combined = wifiPeers.values.toList() + btPeers.values.toList()
        Log.d(TAG, "Updating combined discovered peers count: ${combined.size} (Wi-Fi: ${wifiPeers.size}, BT: ${btPeers.size})")
        _state.update { it.copy(discoveredPeers = combined) }
    }

    @SuppressLint("MissingPermission")
    override suspend fun startDiscovery() {
        Log.i(TAG, "startDiscovery invoked. Checking permissions...")
        // Clear stale peers on new discovery start
        wifiPeers.clear()
        btPeers.clear()
        updateCombinedPeers()

        // 0. Hardware + system-state gates first: these are NOT permission
        //    problems and must never be reported as one.
        val wifiDirectSupported = runCatching {
            context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_WIFI_DIRECT)
        }.getOrDefault(true)
        if (wifiP2pManager == null || !wifiDirectSupported) {
            Log.e(TAG, "Wi-Fi Direct hardware unsupported (manager=${wifiP2pManager != null})")
            _state.update {
                it.copy(
                    status = ConnectionStatus.Error(
                        "Wi-Fi Direct is not supported on this device",
                        R.string.error_wifi_unsupported
                    )
                )
            }
            return
        }

        val wifiEnabled = runCatching {
            (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.isWifiEnabled ?: true
        }.getOrDefault(true)
        if (!wifiEnabled) {
            Log.e(TAG, "Wi-Fi is disabled; discovery aborted")
            _state.update {
                it.copy(
                    status = ConnectionStatus.Error(
                        "Wi-Fi is disabled",
                        R.string.error_wifi_disabled
                    )
                )
            }
            return
        }

        // Location services are required for Wi-Fi Direct discovery below Android 13.
        val locationServicesEnabled = PermissionEnvironment.probe(context).locationServicesEnabled
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && !locationServicesEnabled) {
            Log.e(TAG, "Location services disabled; discovery aborted (SDK ${Build.VERSION.SDK_INT})")
            _state.update {
                it.copy(
                    status = ConnectionStatus.Error(
                        "Location services are disabled",
                        R.string.error_location_disabled
                    )
                )
            }
            return
        }

        val missingPermissions = PermissionManager.missingWifiPermissions(
            Build.VERSION.SDK_INT,
            PermissionManager.grantedPermissions(
                context,
                PermissionManager.requiredWifiRuntimePermissions(Build.VERSION.SDK_INT)
            )
        )
        if (missingPermissions.isNotEmpty()) {
            Log.e(TAG, "Missing required Wi-Fi permissions for discovery: $missingPermissions")
            _state.update {
                it.copy(
                    status = ConnectionStatus.Error(
                        "Missing Wi-Fi Direct permissions",
                        R.string.error_permission_missing
                    )
                )
            }
            return
        }

        Log.d(TAG, "All Wi-Fi Direct requirements satisfied; starting discovery")

        _state.update { it.copy(status = ConnectionStatus.Discovering) }

        // 1. Wi-Fi Direct Discovery (Independent)
        if (wifiP2pManager != null && channel != null) {
            Log.d(TAG, "Initiating WifiP2pManager.discoverPeers...")
            wifiP2pManager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    Log.i(TAG, "discoverPeers onSuccess initiated successfully")
                }

                override fun onFailure(reasonCode: Int) {
                    val errorMsg = mapP2pReasonToText(reasonCode)
                    Log.e(TAG, "discoverPeers onFailure: code=$reasonCode ($errorMsg).")
                    // Do not block Bluetooth discovery if Wi-Fi Direct encounters transient busy/error
                }
            })
        } else {
            Log.w(TAG, "Wi-Fi Direct hardware unavailable or channel null; skipping Wi-Fi P2P discovery")
        }

        // 2. Bluetooth Discovery (Independent Operation)
        if (bluetoothAdapter != null && bluetoothAdapter.isEnabled) {
            val hasScanPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PermissionManager.hasPermission(context, android.Manifest.permission.BLUETOOTH_SCAN)
            } else {
                PermissionManager.hasPermission(context, android.Manifest.permission.BLUETOOTH_ADMIN)
            }
            if (hasScanPermission) {
                try {
                    if (bluetoothAdapter.isDiscovering) {
                        bluetoothAdapter.cancelDiscovery()
                    }
                    val started = bluetoothAdapter.startDiscovery()
                    Log.d(TAG, "Bluetooth startDiscovery initiated: $started")
                } catch (e: SecurityException) {
                    Log.e(TAG, "SecurityException starting Bluetooth discovery", e)
                } catch (e: Exception) {
                    Log.e(TAG, "Error starting Bluetooth discovery", e)
                }
            } else {
                Log.w(TAG, "Missing Bluetooth scan permission for Bluetooth discovery")
            }
        } else {
            Log.w(TAG, "Bluetooth adapter disabled or null; skipping Bluetooth discovery")
        }
    }

    override suspend fun stopDiscovery() {
        Log.i(TAG, "stopDiscovery invoked")
        if (wifiP2pManager != null && channel != null) {
            wifiP2pManager.stopPeerDiscovery(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    Log.d(TAG, "stopPeerDiscovery onSuccess")
                }
                override fun onFailure(reason: Int) {
                    Log.d(TAG, "stopPeerDiscovery onFailure: $reason")
                }
            })
        }
        if (bluetoothAdapter != null) {
            val hasScanPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PermissionManager.hasPermission(context, android.Manifest.permission.BLUETOOTH_SCAN)
            } else {
                PermissionManager.hasPermission(context, android.Manifest.permission.BLUETOOTH_ADMIN)
            }
            if (hasScanPermission) {
                try {
                    bluetoothAdapter.cancelDiscovery()
                    Log.d(TAG, "Bluetooth discovery cancelled")
                } catch (e: SecurityException) {
                    Log.w(TAG, "SecurityException while cancelling Bluetooth discovery", e)
                } catch (e: Exception) {
                    Log.w(TAG, "Exception while cancelling Bluetooth discovery", e)
                }
            }
        }
        _state.update {
            if (it.status is ConnectionStatus.Discovering) {
                it.copy(status = ConnectionStatus.Disconnected)
            } else it
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connectToDevice(peer: PeerDevice) {
        Log.i(TAG, "connectToDevice invoked for peer: ${peer.name} (${peer.address}), type: ${peer.connectionType}")
        if (peer.connectionType == ConnectionType.BLUETOOTH) {
            _state.update {
                it.copy(
                    status = ConnectionStatus.Connected(
                        peer = peer,
                        transport = ConnectionType.BLUETOOTH,
                        isGroupOwner = false,
                        groupOwnerAddress = peer.address
                    ),
                    activeTransport = ConnectionType.BLUETOOTH
                )
            }
        } else {
            if (wifiP2pManager == null || channel == null) {
                Log.e(TAG, "Wi-Fi Direct unavailable during connect")
                _state.update { it.copy(status = ConnectionStatus.Error("Wi-Fi Direct Unavailable")) }
                return
            }
            val config = WifiP2pConfig().apply {
                deviceAddress = peer.address
                wps.setup = WpsInfo.PBC
            }
            _state.update { it.copy(status = ConnectionStatus.Connecting(peer.name), activeTransport = ConnectionType.WIFI_DIRECT) }
            pendingConnectMac = peer.address
            // connect() callbacks are not guaranteed; without a deadline a
            // vanished peer would leave the UI stuck in "Connecting".
            mainHandler.removeCallbacks(connectTimeoutRunnable)
            mainHandler.postDelayed(connectTimeoutRunnable, CONNECT_TIMEOUT_MS)
            wifiP2pManager.connect(channel, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    Log.i(TAG, "wifiP2pManager.connect onSuccess submitted for ${peer.name}")
                }

                override fun onFailure(reasonCode: Int) {
                    val errorMsg = mapP2pReasonToText(reasonCode)
                    Log.e(TAG, "wifiP2pManager.connect onFailure: code=$reasonCode ($errorMsg)")
                    pendingConnectMac = null
                    mainHandler.removeCallbacks(connectTimeoutRunnable)
                    _state.update { it.copy(status = ConnectionStatus.Error("Wi-Fi Direct connection to ${peer.name} failed: $errorMsg")) }
                }
            })
        }
    }

    override suspend fun disconnect() {
        Log.i(TAG, "disconnect invoked")
        pendingConnectMac = null
        mainHandler.removeCallbacks(connectTimeoutRunnable)
        if (wifiP2pManager != null && channel != null) {
            wifiP2pManager.removeGroup(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    Log.d(TAG, "removeGroup onSuccess")
                }
                override fun onFailure(reason: Int) {
                    Log.d(TAG, "removeGroup onFailure: $reason")
                }
            })
        }
        _state.update { it.copy(status = ConnectionStatus.Disconnected) }
    }

    override suspend fun startReceivingMode() {
        Log.i(TAG, "startReceivingMode invoked")
        startDiscovery()
    }

    override suspend fun stopReceivingMode() {
        Log.i(TAG, "stopReceivingMode invoked")
        stopDiscovery()
        disconnect()
    }

    private fun handleWifiConnectionInfoAvailable(info: WifiP2pInfo) {
        val groupOwnerIp = info.groupOwnerAddress?.hostAddress ?: ""
        val isGroupOwner = info.isGroupOwner
        Log.i(TAG, "Wi-Fi Connection Info Available: isGroupOwner=$isGroupOwner, groupOwnerAddress=$groupOwnerIp")

        // Prefer the peer we actually dialed; fall back to any available
        // Wi-Fi peer for inbound/group-owner-initiated connections.
        val dialedMac = pendingConnectMac
        pendingConnectMac = null
        mainHandler.removeCallbacks(connectTimeoutRunnable)
        val wifiPeersAvailable = _state.value.discoveredPeers.filter {
            it.connectionType == ConnectionType.WIFI_DIRECT && it.isAvailable
        }
        val connectedPeer = wifiPeersAvailable.firstOrNull {
            dialedMac != null && (it.address == dialedMac || it.id == dialedMac)
        } ?: wifiPeersAvailable.firstOrNull()
            ?: PeerDevice(
                id = "wifi_connected",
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
                ),
                activeTransport = ConnectionType.WIFI_DIRECT
            )
        }
    }

    private fun mapWifiP2pDeviceToDomain(device: WifiP2pDevice): PeerDevice {
        val name = if (device.deviceName.isNotBlank()) device.deviceName else "Android Device (${device.deviceAddress.takeLast(4)})"
        return PeerDevice(
            id = device.deviceAddress,
            name = name,
            address = device.deviceAddress,
            deviceType = "Android Device",
            connectionType = ConnectionType.WIFI_DIRECT,
            signalStrength = 100,
            isAvailable = device.status == WifiP2pDevice.AVAILABLE
        )
    }

    private fun mapP2pReasonToText(reasonCode: Int): String {
        return when (reasonCode) {
            WifiP2pManager.P2P_UNSUPPORTED -> "Wi-Fi Direct is unsupported"
            WifiP2pManager.ERROR -> "Internal framework error"
            WifiP2pManager.BUSY -> "Framework busy"
            else -> "Reason code $reasonCode"
        }
    }
}
