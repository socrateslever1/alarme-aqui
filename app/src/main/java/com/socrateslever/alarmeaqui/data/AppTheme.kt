package com.socrateslever.alarmeaqui.data

/**
 * Visual identity of Alarme Aqui, chosen by the user in Settings > Appearance.
 * AUTOMATICO is the default for anyone who never chose: light by day
 * (Amanhecer), dark by night (Noite na estrada), by the device local hour.
 * A manual choice is always respected.
 */
enum class AppTheme(val id: String) {
    AUTOMATICO("automatico"),
    NOITE("noite"),
    AMANHECER("amanhecer"),
    MAPA_TOTAL("mapa_total");

    /** Theme actually rendered at [hour] (0-23, local time). */
    fun resolvedAt(hour: Int): AppTheme = when (this) {
        AUTOMATICO -> if (isDayHour(hour)) AMANHECER else NOITE
        else -> this
    }

    /** Whether the rendered theme is dark at [hour]; Mapa total darkens at night. */
    fun isDarkAt(hour: Int): Boolean = when (resolvedAt(hour)) {
        NOITE -> true
        MAPA_TOTAL -> !isDayHour(hour)
        else -> false
    }

    companion object {
        /** Light from 06:00 to 17:59, dark outside that. */
        fun isDayHour(hour: Int): Boolean = hour in 6..17

        fun fromId(id: String?): AppTheme =
            entries.firstOrNull { it.id == id } ?: AUTOMATICO
    }
}
