package com.techvisiondz.techyshare.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.domain.repository.SettingsRepository
import com.techvisiondz.techyshare.settings.AppSettings
import com.techvisiondz.techyshare.settings.LanguageOption
import com.techvisiondz.techyshare.settings.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class SharedPreferencesSettingsRepository(context: Context) : SettingsRepository {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    override fun getSettings(): Flow<AppSettings> = _settings.asStateFlow()

    override suspend fun updateDeviceName(name: String) {
        prefs.edit().putString(KEY_DEVICE_NAME, name).apply()
        _settings.value = loadSettings()
    }

    override suspend fun updateThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _settings.value = loadSettings()
    }

    override suspend fun updatePreferredTransport(transport: ConnectionType) {
        prefs.edit().putString(KEY_PREFERRED_TRANSPORT, transport.name).apply()
        _settings.value = loadSettings()
    }

    override suspend fun updateLanguage(language: LanguageOption) {
        prefs.edit().putString(KEY_LANGUAGE, language.name).apply()
        _settings.value = loadSettings()
    }

    override suspend fun updateNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFICATIONS_ENABLED, enabled).apply()
        _settings.value = loadSettings()
    }

    private fun loadSettings(): AppSettings {
        val deviceName = prefs.getString(KEY_DEVICE_NAME, "TechyShare_Device") ?: "TechyShare_Device"
        val themeStr = prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.name) ?: ThemeMode.DARK.name
        val themeMode = try { ThemeMode.valueOf(themeStr) } catch (_: Exception) { ThemeMode.DARK }

        val transportStr = prefs.getString(KEY_PREFERRED_TRANSPORT, ConnectionType.WIFI_DIRECT.name) ?: ConnectionType.WIFI_DIRECT.name
        val transport = try { ConnectionType.valueOf(transportStr) } catch (_: Exception) { ConnectionType.WIFI_DIRECT }

        val langStr = prefs.getString(KEY_LANGUAGE, LanguageOption.ENGLISH.name) ?: LanguageOption.ENGLISH.name
        val language = try { LanguageOption.valueOf(langStr) } catch (_: Exception) { LanguageOption.ENGLISH }

        return AppSettings(
            deviceName = deviceName,
            themeMode = themeMode,
            preferredTransport = transport,
            language = language,
            storageLocation = "Download/TechyShare",
            notificationsEnabled = prefs.getBoolean(KEY_NOTIFICATIONS_ENABLED, true)
        )
    }

    companion object {
        private const val PREF_NAME = "techy_share_settings"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_PREFERRED_TRANSPORT = "preferred_transport"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"
    }
}
