package com.techvisiondz.techyshare.domain.repository

import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.settings.AppSettings
import com.techvisiondz.techyshare.settings.LanguageOption
import com.techvisiondz.techyshare.settings.ThemeMode
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    fun getSettings(): Flow<AppSettings>
    suspend fun updateDeviceName(name: String)
    suspend fun updateThemeMode(mode: ThemeMode)
    suspend fun updatePreferredTransport(transport: ConnectionType)
    suspend fun updateLanguage(language: LanguageOption)
    suspend fun updateNotificationsEnabled(enabled: Boolean)
}
