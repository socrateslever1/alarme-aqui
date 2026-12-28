package com.socrateslever.alarmeaqui.data

/**
 * RingtoneSettings
 */
data class RingtoneSettings(
    /** If Enabled */
    val enabled: Boolean = true,
    /** Ringtone URI (null = default) */
    val ringtoneUri: String? = null,
    /** Ringtone Name */
    val ringtoneName: String? = null
)
