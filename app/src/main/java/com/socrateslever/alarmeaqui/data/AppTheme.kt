package com.socrateslever.alarmeaqui.data

/**
 * Visual identity of Alarme Aqui, chosen by the user in Settings > Appearance.
 * NOITE is the default: sleep, path, alarm and arrival at night.
 */
enum class AppTheme(val id: String) {
    NOITE("noite"),
    AMANHECER("amanhecer"),
    MAPA_TOTAL("mapa_total");

    companion object {
        fun fromId(id: String?): AppTheme =
            entries.firstOrNull { it.id == id } ?: NOITE
    }
}
