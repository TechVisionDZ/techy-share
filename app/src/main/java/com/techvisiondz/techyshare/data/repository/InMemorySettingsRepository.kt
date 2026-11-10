package com.techvisiondz.techyshare.data.repository

import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.repository.SettingsRepository
import com.techvisiondz.techyshare.settings.AppSettings
import com.techvisiondz.techyshare.settings.LanguageOption
import com.techvisiondz.techyshare.settings.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class InMemorySettingsRepository : SettingsRepository {

    private val _settings = MutableStateFlow(AppSettings())

    override fun getSettings(): Flow<AppSettings> = _settings.asStateFlow()

    override suspend fun updateDeviceName(name: String) {
        _settings.update { it.copy(deviceName = name) }
    }

    override suspend fun updateThemeMode(mode: ThemeMode) {
        _settings.update { it.copy(themeMode = mode) }
    }

    override suspend fun updatePreferredTransport(transport: ConnectionType) {
        _settings.update { it.copy(preferredTransport = transport) }
    }

    override suspend fun updateLanguage(language: LanguageOption) {
        _settings.update { it.copy(language = language) }
    }

    override suspend fun updateNotificationsEnabled(enabled: Boolean) {
        _settings.update { it.copy(notificationsEnabled = enabled) }
    }
}
