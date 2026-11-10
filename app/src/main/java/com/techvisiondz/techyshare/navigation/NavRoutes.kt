package com.techvisiondz.techyshare.navigation

sealed class NavRoutes(val route: String) {
    object Home : NavRoutes("home")
    object Send : NavRoutes("send")
    object Devices : NavRoutes("devices")
    object Transfer : NavRoutes("transfer")
    object Receive : NavRoutes("receive")
    object History : NavRoutes("history")
    object Settings : NavRoutes("settings")

    // Settings sub-pages (no bottom bar, back arrow in the top bar).
    object SettingsNotifications : NavRoutes("settings_notifications")
    object SettingsPermissions : NavRoutes("settings_permissions")
    object SettingsPrivacy : NavRoutes("settings_privacy")
    object SettingsAbout : NavRoutes("settings_about")

    companion object {
        /** Settings sub-pages that render as focused detail screens. */
        val settingsSubPages = listOf(
            SettingsNotifications,
            SettingsPermissions,
            SettingsPrivacy,
            SettingsAbout
        )
    }
}
