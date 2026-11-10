package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.data.repository.InMemorySettingsRepository
import com.techvisiondz.techyshare.domain.model.ConnectionType
import com.techvisiondz.techyshare.settings.LanguageOption
import com.techvisiondz.techyshare.settings.ThemeMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SettingsRepositoryTest {

    private lateinit var repository: InMemorySettingsRepository

    @Before
    fun setup() {
        repository = InMemorySettingsRepository()
    }

    @Test
    fun updateDeviceName_updatesSetting() = runTest {
        repository.updateDeviceName("Custom Phone Name")
        val settings = repository.getSettings().first()
        assertEquals("Custom Phone Name", settings.deviceName)
    }

    @Test
    fun updateThemeMode_updatesSetting() = runTest {
        repository.updateThemeMode(ThemeMode.LIGHT)
        val settings = repository.getSettings().first()
        assertEquals(ThemeMode.LIGHT, settings.themeMode)
    }

    @Test
    fun updatePreferredTransport_updatesSetting() = runTest {
        repository.updatePreferredTransport(ConnectionType.BLUETOOTH)
        val settings = repository.getSettings().first()
        assertEquals(ConnectionType.BLUETOOTH, settings.preferredTransport)
    }

    @Test
    fun updateLanguage_updatesSetting() = runTest {
        repository.updateLanguage(LanguageOption.ARABIC)
        val settings = repository.getSettings().first()
        assertEquals(LanguageOption.ARABIC, settings.language)
    }

    @Test
    fun notificationsEnabled_defaultsToTrue() = runTest {
        assertEquals(true, repository.getSettings().first().notificationsEnabled)
    }

    @Test
    fun updateNotificationsEnabled_updatesSetting() = runTest {
        repository.updateNotificationsEnabled(false)
        assertEquals(false, repository.getSettings().first().notificationsEnabled)
        repository.updateNotificationsEnabled(true)
        assertEquals(true, repository.getSettings().first().notificationsEnabled)
    }
}
