package com.techvisiondz.techyshare.navigation

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.techvisiondz.techyshare.R
import com.techvisiondz.techyshare.presentation.components.TechyBottomBar
import com.techvisiondz.techyshare.presentation.components.TechyTopBar
import com.techvisiondz.techyshare.presentation.devices.DevicesScreen
import com.techvisiondz.techyshare.presentation.devices.DevicesViewModel
import com.techvisiondz.techyshare.presentation.history.HistoryScreen
import com.techvisiondz.techyshare.presentation.history.HistoryViewModel
import com.techvisiondz.techyshare.presentation.home.HomeScreen
import com.techvisiondz.techyshare.presentation.home.HomeViewModel
import com.techvisiondz.techyshare.presentation.receive.ReceiveScreen
import com.techvisiondz.techyshare.presentation.receive.ReceiveViewModel
import com.techvisiondz.techyshare.presentation.send.SendScreen
import com.techvisiondz.techyshare.presentation.send.SendViewModel
import com.techvisiondz.techyshare.presentation.settings.AboutScreen
import com.techvisiondz.techyshare.presentation.settings.NotificationsScreen
import com.techvisiondz.techyshare.presentation.settings.PermissionsScreen
import com.techvisiondz.techyshare.presentation.settings.PrivacyPolicyScreen
import com.techvisiondz.techyshare.presentation.settings.SettingsScreen
import com.techvisiondz.techyshare.presentation.settings.SettingsViewModel
import com.techvisiondz.techyshare.presentation.transfer.TransferScreen
import com.techvisiondz.techyshare.presentation.transfer.TransferViewModel
import com.techvisiondz.techyshare.settings.AppLocale
import com.techvisiondz.techyshare.settings.LanguageOption
import com.techvisiondz.techyshare.settings.ThemeMode

@Composable
fun AppNavigation(
    homeViewModel: HomeViewModel,
    sendViewModel: SendViewModel,
    devicesViewModel: DevicesViewModel,
    transferViewModel: TransferViewModel,
    receiveViewModel: ReceiveViewModel,
    historyViewModel: HistoryViewModel,
    settingsViewModel: SettingsViewModel,
    navController: NavHostController = rememberNavController()
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: NavRoutes.Home.route
    val isSettingsSubPage =
        NavRoutes.settingsSubPages.any { it.route == currentRoute }

    val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val sendUiState by sendViewModel.uiState.collectAsStateWithLifecycle()
    val devicesUiState by devicesViewModel.uiState.collectAsStateWithLifecycle()
    val transferUiState by transferViewModel.uiState.collectAsStateWithLifecycle()
    val receiveUiState by receiveViewModel.uiState.collectAsStateWithLifecycle()
    val historyUiState by historyViewModel.uiState.collectAsStateWithLifecycle()
    val settingsState by settingsViewModel.settings.collectAsStateWithLifecycle()

    val isDarkTheme = when (settingsState.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    // Layout direction follows the activity configuration, which already
    // reflects the per-app locale (RTL for Arabic) — no manual override.
    // The effective language may also come from Android 13+ per-app system
    // settings, so it is read from the live configuration.
    val context = LocalContext.current
    val currentLanguage = remember(context) { AppLocale.currentOption(context) }

    Scaffold(
            topBar = {
                val title = when (currentRoute) {
                    NavRoutes.Send.route -> stringResource(R.string.send_title)
                    NavRoutes.Devices.route -> stringResource(R.string.devices_title)
                    NavRoutes.Transfer.route -> stringResource(R.string.transfer_title)
                    NavRoutes.Receive.route -> stringResource(R.string.receive_title)
                    NavRoutes.History.route -> stringResource(R.string.history_title)
                    NavRoutes.Settings.route -> stringResource(R.string.settings_title)
                    NavRoutes.SettingsNotifications.route ->
                        stringResource(R.string.settings_notifications_title)
                    NavRoutes.SettingsPermissions.route ->
                        stringResource(R.string.settings_permissions_title)
                    NavRoutes.SettingsPrivacy.route ->
                        stringResource(R.string.settings_privacy_title)
                    NavRoutes.SettingsAbout.route ->
                        stringResource(R.string.settings_about_title)
                    else -> stringResource(R.string.home_title)
                }

                TechyTopBar(
                    title = title,
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = {
                        settingsViewModel.updateThemeMode(
                            if (isDarkTheme) ThemeMode.LIGHT else ThemeMode.DARK
                        )
                    },
                    onBack = if (isSettingsSubPage) {
                        { navController.popBackStack() }
                    } else {
                        null
                    }
                )
            },
            bottomBar = {
                if (!isSettingsSubPage) {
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
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = NavRoutes.Home.route,
                modifier = Modifier.padding(innerPadding)
            ) {
                composable(NavRoutes.Home.route) {
                    HomeScreen(
                        connectionStatus = homeUiState.connectivityState.status,
                        activeTransport = homeUiState.connectivityState.activeTransport,
                        recentTransfers = homeUiState.recentTransfers,
                        onNavigateToSend = { navController.navigate(NavRoutes.Send.route) },
                        onNavigateToReceive = { navController.navigate(NavRoutes.Receive.route) },
                        onNavigateToHistory = { navController.navigate(NavRoutes.History.route) }
                    )
                }

                composable(NavRoutes.Send.route) {
                    SendScreen(
                        uiState = sendUiState,
                        onSelectCategory = { sendViewModel.selectCategory(it) },
                        onAddUris = { uris ->
                            sendViewModel.addSelectedUris(context, uris)
                        },
                        onAddFolderUri = { uri ->
                            sendViewModel.addSelectedFolderTree(context, uri)
                        },
                        onRemoveFile = { sendViewModel.removeFile(it) },
                        onClearSelection = { sendViewModel.clearSelection() },
                        onContinueToDevices = { navController.navigate(NavRoutes.Devices.route) }
                    )
                }

                composable(NavRoutes.Devices.route) {
                    DevicesScreen(
                        uiState = devicesUiState,
                        onStartScan = { devicesViewModel.startScan() },
                        onSelectPeer = { devicesViewModel.selectPeer(it) },
                        onConnectToSelected = { devicesViewModel.connectToSelected() },
                        onStartTransfer = {
                            val targetPeer = devicesUiState.selectedPeer
                            if (targetPeer != null) {
                                transferViewModel.initTransferSession(
                                    peer = targetPeer,
                                    files = sendUiState.selectedFiles
                                )
                                navController.navigate(NavRoutes.Transfer.route)
                            }
                        }
                    )
                }

                composable(NavRoutes.Transfer.route) {
                    TransferScreen(
                        uiState = transferUiState,
                        onTogglePause = { transferViewModel.togglePause() },
                        onCancelTransfer = { transferViewModel.cancelTransfer() },
                        onConfirmSecurity = { id ->
                            transferViewModel.respondToSecurityPrompt(id, approved = true)
                        },
                        onDeclineSecurity = { id ->
                            transferViewModel.respondToSecurityPrompt(id, approved = false)
                        },
                        onDoneClick = {
                            sendViewModel.clearSelection()
                            navController.navigate(NavRoutes.Home.route) {
                                popUpTo(NavRoutes.Home.route) { inclusive = true }
                            }
                        }
                    )
                }

                composable(NavRoutes.Receive.route) {
                    ReceiveScreen(
                        uiState = receiveUiState,
                        onToggleReceiving = { receiveViewModel.toggleReceiving(it) },
                        onAcceptIncoming = { receiveViewModel.acceptIncoming() },
                        onDeclineIncoming = { receiveViewModel.declineIncoming() },
                        onConfirmSecurity = { id ->
                            receiveViewModel.respondToSecurityPrompt(id, approved = true)
                        },
                        onDeclineSecurity = { id ->
                            receiveViewModel.respondToSecurityPrompt(id, approved = false)
                        }
                    )
                }

                composable(NavRoutes.History.route) {
                    HistoryScreen(
                        uiState = historyUiState,
                        onSelectTab = { historyViewModel.selectTab(it) },
                        onSearchQueryChange = { historyViewModel.updateSearchQuery(it) },
                        onShowClearConfirmation = { historyViewModel.showClearConfirmationDialog() },
                        onHideClearConfirmation = { historyViewModel.hideClearConfirmationDialog() },
                        onConfirmClearHistory = { historyViewModel.confirmClearHistory() }
                    )
                }

                composable(NavRoutes.Settings.route) {
                    SettingsScreen(
                        settings = settingsState,
                        currentLanguage = currentLanguage,
                        onUpdateDeviceName = { settingsViewModel.updateDeviceName(it) },
                        onUpdateThemeMode = { settingsViewModel.updateThemeMode(it) },
                        onUpdatePreferredTransport = { settingsViewModel.updatePreferredTransport(it) },
                        onUpdateLanguage = { option ->
                            settingsViewModel.updateLanguage(option)
                            context.findActivity()?.let { activity ->
                                // On Android 13+ the system per-app locale
                                // mechanism recreates the activity; below that
                                // AppLocale recreates it directly.
                                AppLocale.apply(activity, option)
                            }
                        },
                        onOpenNotifications = {
                            navController.navigate(NavRoutes.SettingsNotifications.route)
                        },
                        onOpenPermissions = {
                            navController.navigate(NavRoutes.SettingsPermissions.route)
                        },
                        onOpenPrivacy = {
                            navController.navigate(NavRoutes.SettingsPrivacy.route)
                        },
                        onOpenAbout = {
                            navController.navigate(NavRoutes.SettingsAbout.route)
                        }
                    )
                }

                composable(NavRoutes.SettingsNotifications.route) {
                    NotificationsScreen(
                        settings = settingsState,
                        onUpdateNotificationsEnabled = {
                            settingsViewModel.updateNotificationsEnabled(it)
                        }
                    )
                }

                composable(NavRoutes.SettingsPermissions.route) {
                    PermissionsScreen(
                        onOpenNotificationSettings = {
                            navController.navigate(NavRoutes.SettingsNotifications.route)
                        }
                    )
                }

                composable(NavRoutes.SettingsPrivacy.route) {
                    PrivacyPolicyScreen()
                }

                composable(NavRoutes.SettingsAbout.route) {
                    AboutScreen(
                        onOpenPrivacy = {
                            navController.navigate(NavRoutes.SettingsPrivacy.route)
                        }
                    )
                }
            }
        }
    }

private tailrec fun android.content.Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
