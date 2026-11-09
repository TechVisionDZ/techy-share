package com.techvisiondz.techyshare.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.techvisiondz.techyshare.connectivity.ConnectivityManager
import com.techvisiondz.techyshare.domain.model.PeerDevice
import com.techvisiondz.techyshare.domain.repository.SettingsRepository
import com.techvisiondz.techyshare.domain.repository.TransferHistoryRepository
import com.techvisiondz.techyshare.presentation.components.TechyBottomBar
import com.techvisiondz.techyshare.presentation.components.TechyTopBar
import com.techvisiondz.techyshare.presentation.history.HistoryScreen
import com.techvisiondz.techyshare.presentation.home.HomeScreen
import com.techvisiondz.techyshare.presentation.receive.ReceiveScreen
import com.techvisiondz.techyshare.presentation.send.SendScreen
import com.techvisiondz.techyshare.presentation.settings.SettingsScreen
import com.techvisiondz.techyshare.settings.AppSettings
import com.techvisiondz.techyshare.settings.ThemeMode
import kotlinx.coroutines.launch

@Composable
fun AppNavigation(
    connectivityManager: ConnectivityManager,
    historyRepository: TransferHistoryRepository,
    settingsRepository: SettingsRepository,
    navController: NavHostController = rememberNavController()
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: NavRoutes.Home.route

    val connectivityState by connectivityManager.state.collectAsState()
    val historyRecords by historyRepository.getHistory().collectAsState(initial = emptyList())
    val settings by settingsRepository.getSettings().collectAsState(initial = AppSettings())

    val coroutineScope = rememberCoroutineScope()
    var selectedPeerDevice by remember { mutableStateOf<PeerDevice?>(null) }
    var isReceivingModeActive by remember { mutableStateOf(false) }

    val isDarkTheme = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
    }

    Scaffold(
        topBar = {
            TechyTopBar(
                title = when (currentRoute) {
                    NavRoutes.Send.route -> "Send Files"
                    NavRoutes.Receive.route -> "Receive Files"
                    NavRoutes.History.route -> "Transfer History"
                    NavRoutes.Settings.route -> "Settings"
                    else -> "Techy Share"
                },
                isDarkTheme = isDarkTheme,
                onToggleTheme = {
                    coroutineScope.launch {
                        settingsRepository.updateThemeMode(
                            if (isDarkTheme) ThemeMode.LIGHT else ThemeMode.DARK
                        )
                    }
                }
            )
        },
        bottomBar = {
            TechyBottomBar(
                currentRoute = currentRoute,
                onNavigate = { route ->
                    navController.navigate(route) {
                        popUpTo(NavRoutes.Home.route) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            )
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = NavRoutes.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(NavRoutes.Home.route) {
                HomeScreen(
                    connectionStatus = connectivityState.status,
                    activeTransport = connectivityState.activeTransport,
                    recentTransfers = historyRecords,
                    onNavigateToSend = { navController.navigate(NavRoutes.Send.route) },
                    onNavigateToReceive = { navController.navigate(NavRoutes.Receive.route) },
                    onNavigateToHistory = { navController.navigate(NavRoutes.History.route) }
                )
            }

            composable(NavRoutes.Send.route) {
                SendScreen(
                    discoveredDevices = connectivityState.discoveredPeers,
                    selectedDevice = selectedPeerDevice,
                    isSearching = connectivityState.status is com.techvisiondz.techyshare.domain.model.ConnectionStatus.Discovering,
                    onSelectDevice = { selectedPeerDevice = it },
                    onStartScan = {
                        coroutineScope.launch {
                            connectivityManager.startDiscovery()
                        }
                    },
                    onSendClick = {
                        selectedPeerDevice?.let { device ->
                            coroutineScope.launch {
                                connectivityManager.connectToDevice(device)
                            }
                        }
                    }
                )
            }

            composable(NavRoutes.Receive.route) {
                ReceiveScreen(
                    isReceivingActive = isReceivingModeActive,
                    deviceName = settings.deviceName,
                    onToggleReceiving = { active ->
                        isReceivingModeActive = active
                        coroutineScope.launch {
                            if (active) {
                                connectivityManager.startReceivingMode()
                            } else {
                                connectivityManager.stopReceivingMode()
                            }
                        }
                    }
                )
            }

            composable(NavRoutes.History.route) {
                HistoryScreen(
                    historyRecords = historyRecords,
                    onClearHistory = {
                        coroutineScope.launch {
                            historyRepository.clearHistory()
                        }
                    }
                )
            }

            composable(NavRoutes.Settings.route) {
                SettingsScreen(
                    settings = settings,
                    onUpdateDeviceName = { name ->
                        coroutineScope.launch { settingsRepository.updateDeviceName(name) }
                    },
                    onUpdateThemeMode = { mode ->
                        coroutineScope.launch { settingsRepository.updateThemeMode(mode) }
                    },
                    onUpdatePreferredTransport = { transport ->
                        coroutineScope.launch { settingsRepository.updatePreferredTransport(transport) }
                    },
                    onUpdateLanguage = { lang ->
                        coroutineScope.launch { settingsRepository.updateLanguage(lang) }
                    }
                )
            }
        }
    }
}
