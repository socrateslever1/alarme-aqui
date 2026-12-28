package com.socrateslever.alarmeaqui.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed interface MainRoutes {
    @Serializable
    data object Home : MainRoutes

    @Serializable
    data object Time : MainRoutes

    @Serializable
    data object PlaceReminders : MainRoutes

    @Serializable
    data object Presence : MainRoutes

    /** Casa inteligente (Tuya): tela dentro da aba Presença. */
    @Serializable
    data object Casa : MainRoutes

    @Serializable
    data object Settings : MainRoutes
}
