package com.techvisiondz.techyshare.settings

import com.techvisiondz.techyshare.domain.model.ConnectionType

data class AppSettings(
    val deviceName: String = "TechyShare_Device",
    val themeMode: ThemeMode = ThemeMode.DARK,
    val preferredTransport: ConnectionType = ConnectionType.WIFI_DIRECT,
    val language: LanguageOption = LanguageOption.ENGLISH,
    val storageLocation: String = "Download/TechyShare",
    val notificationsEnabled: Boolean = true
)
