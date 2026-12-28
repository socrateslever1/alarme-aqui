package com.socrateslever.alarmeaqui.service

import com.google.android.gms.location.Priority

/**
 * Adaptive monitoring zones. FAR used to turn GPS fully off and rely on
 * geofences only, which left the active screen stuck on "searching GPS"
 * with no distance until the 5 km warning geofence fired. FAR now keeps
 * low-frequency balanced updates so distance/position always flow.
 */
internal object MonitoringPolicy {
    const val FAR_DISTANCE_THRESHOLD = 5000f
    const val NEAR_DISTANCE_THRESHOLD = 2000f

    const val FAR_UPDATE_INTERVAL = 120_000L
    const val MID_UPDATE_INTERVAL = 60_000L
    const val NEAR_UPDATE_INTERVAL = 15_000L

    fun zoneFor(distanceMeters: Float): GeoAlarmService.MonitoringZone = when {
        distanceMeters > FAR_DISTANCE_THRESHOLD -> GeoAlarmService.MonitoringZone.FAR
        distanceMeters > NEAR_DISTANCE_THRESHOLD -> GeoAlarmService.MonitoringZone.MID
        else -> GeoAlarmService.MonitoringZone.NEAR
    }

    fun updateIntervalMillis(zone: GeoAlarmService.MonitoringZone): Long = when (zone) {
        GeoAlarmService.MonitoringZone.FAR -> FAR_UPDATE_INTERVAL
        GeoAlarmService.MonitoringZone.MID -> MID_UPDATE_INTERVAL
        GeoAlarmService.MonitoringZone.NEAR -> NEAR_UPDATE_INTERVAL
    }

    fun priority(zone: GeoAlarmService.MonitoringZone): Int = when (zone) {
        GeoAlarmService.MonitoringZone.NEAR -> Priority.PRIORITY_HIGH_ACCURACY
        else -> Priority.PRIORITY_BALANCED_POWER_ACCURACY
    }
}
