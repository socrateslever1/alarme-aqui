package com.socrateslever.alarmeaqui.service

import android.content.Context
import android.location.Location

/** Last fix received by the monitoring service, for the settings diagnostic. */
object LocationDiagnosticsStore {
    private const val PREFS = "location_diagnostics"
    private const val KEY_LAT = "lat"
    private const val KEY_LNG = "lng"
    private const val KEY_TIME = "time"
    private const val KEY_PROVIDER = "provider"
    private const val KEY_ACCURACY = "accuracy"

    data class LastFix(
        val latitude: Double,
        val longitude: Double,
        val timeMillis: Long,
        val provider: String?,
        val accuracyMeters: Float?,
    )

    fun save(context: Context, location: Location) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAT, location.latitude.toString())
            .putString(KEY_LNG, location.longitude.toString())
            .putLong(KEY_TIME, location.time)
            .putString(KEY_PROVIDER, location.provider)
            .putFloat(KEY_ACCURACY, if (location.hasAccuracy()) location.accuracy else -1f)
            .apply()
    }

    fun read(context: Context): LastFix? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lat = prefs.getString(KEY_LAT, null)?.toDoubleOrNull() ?: return null
        val lng = prefs.getString(KEY_LNG, null)?.toDoubleOrNull() ?: return null
        val accuracy = prefs.getFloat(KEY_ACCURACY, -1f)
        return LastFix(
            latitude = lat,
            longitude = lng,
            timeMillis = prefs.getLong(KEY_TIME, 0L),
            provider = prefs.getString(KEY_PROVIDER, null),
            accuracyMeters = accuracy.takeIf { it >= 0f },
        )
    }
}
