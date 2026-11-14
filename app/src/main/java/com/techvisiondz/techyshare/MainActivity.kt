package com.techvisiondz.techyshare

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.techvisiondz.techyshare.core.theme.TechyShareTheme
import com.techvisiondz.techyshare.data.connectivity.AndroidDualConnectivityManager
import com.techvisiondz.techyshare.data.repository.SharedPreferencesSettingsRepository
import com.techvisiondz.techyshare.data.repository.SqliteTransferHistoryRepository
import com.techvisiondz.techyshare.filetransfer.engine.RealFileTransferEngine
import com.techvisiondz.techyshare.navigation.AppNavigation
import com.techvisiondz.techyshare.presentation.devices.DevicesViewModel
import com.techvisiondz.techyshare.presentation.history.HistoryViewModel
import com.techvisiondz.techyshare.presentation.home.HomeViewModel
import com.techvisiondz.techyshare.presentation.receive.ReceiveViewModel
import com.techvisiondz.techyshare.presentation.send.SendViewModel
import com.techvisiondz.techyshare.presentation.settings.SettingsViewModel
import com.techvisiondz.techyshare.presentation.transfer.TransferViewModel
import com.techvisiondz.techyshare.settings.AppSettings
import com.techvisiondz.techyshare.settings.AppLocale
import com.techvisiondz.techyshare.settings.ThemeMode

class MainActivity : ComponentActivity() {

    private val connectivityManager by lazy { AndroidDualConnectivityManager(applicationContext) }
    private val historyRepository by lazy { SqliteTransferHistoryRepository(applicationContext) }
    private val settingsRepository by lazy { SharedPreferencesSettingsRepository(applicationContext) }
    // Process-scoped singleton so in-flight transfers, the listening
    // sockets and pending handshakes survive Activity recreation
    // (rotation, locale change, process-backed configuration changes).
    private val fileTransferEngine by lazy {
        RealFileTransferEngine.getInstance(applicationContext, historyRepository, settingsRepository)
    }

    private val homeViewModel by lazy { HomeViewModel(connectivityManager, historyRepository) }
    private val sendViewModel by lazy { SendViewModel() }
    private val devicesViewModel by lazy { DevicesViewModel(connectivityManager) }
    private val transferViewModel by lazy { TransferViewModel(fileTransferEngine) }
    private val receiveViewModel by lazy { ReceiveViewModel(connectivityManager, settingsRepository, fileTransferEngine) }
    private val historyViewModel by lazy { HistoryViewModel(historyRepository) }
    private val settingsViewModel by lazy { SettingsViewModel(settingsRepository) }

    /**
     * Applies the user's selected language (Arabic, English, French, Russian
     * or system default) to the whole activity before any resource is inflated,
     * so string resources, plurals and layout direction are consistent on all
     * Android versions. On Android 13+ the platform per-app locale takes
     * precedence when set.
     */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.resolveContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by settingsRepository.getSettings().collectAsState(initial = AppSettings())
            val isDarkTheme = when (settings.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            TechyShareTheme(darkTheme = isDarkTheme) {
                AppNavigation(
                    homeViewModel = homeViewModel,
                    sendViewModel = sendViewModel,
                    devicesViewModel = devicesViewModel,
                    transferViewModel = transferViewModel,
                    receiveViewModel = receiveViewModel,
                    historyViewModel = historyViewModel,
                    settingsViewModel = settingsViewModel
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // The engine is process-scoped: stopping its listeners here would
        // kill receiving for the next Activity instance and orphan active
        // transfers. The engine manages its own lifecycle; the OS reclaims
        // everything on process death.
        connectivityManager.unregisterReceiver()
    }
}
