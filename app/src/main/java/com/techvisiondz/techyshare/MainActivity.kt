package com.techvisiondz.techyshare

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.techvisiondz.techyshare.core.theme.TechyShareTheme
import com.techvisiondz.techyshare.data.connectivity.FakeConnectivityManager
import com.techvisiondz.techyshare.data.repository.InMemorySettingsRepository
import com.techvisiondz.techyshare.data.repository.InMemoryTransferHistoryRepository
import com.techvisiondz.techyshare.navigation.AppNavigation
import com.techvisiondz.techyshare.settings.AppSettings
import com.techvisiondz.techyshare.settings.ThemeMode

class MainActivity : ComponentActivity() {

    private val connectivityManager by lazy { FakeConnectivityManager() }
    private val historyRepository by lazy { InMemoryTransferHistoryRepository() }
    private val settingsRepository by lazy { InMemorySettingsRepository() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by settingsRepository.getSettings().collectAsState(initial = AppSettings())
            val isDarkTheme = when (settings.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
            }

            TechyShareTheme(darkTheme = isDarkTheme) {
                AppNavigation(
                    connectivityManager = connectivityManager,
                    historyRepository = historyRepository,
                    settingsRepository = settingsRepository
                )
            }
        }
    }
}
