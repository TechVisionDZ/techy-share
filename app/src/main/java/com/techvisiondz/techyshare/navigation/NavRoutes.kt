package com.techvisiondz.techyshare.navigation

sealed class NavRoutes(val route: String) {
    object Home : NavRoutes("home")
    object Send : NavRoutes("send")
    object Devices : NavRoutes("devices")
    object Transfer : NavRoutes("transfer")
    object Receive : NavRoutes("receive")
    object History : NavRoutes("history")
    object Settings : NavRoutes("settings")
}
