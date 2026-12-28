package com.socrateslever.alarmeaqui.service

import com.google.android.gms.location.Priority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MonitoringPolicyTest {
    @Test
    fun `far destination stays in far zone but keeps location updates flowing`() {
        // Manaus -> Itacoatiara is ~270 km: this is the reported stuck case.
        val zone = MonitoringPolicy.zoneFor(270_000f)
        assertEquals(GeoAlarmService.MonitoringZone.FAR, zone)
        assertTrue(MonitoringPolicy.updateIntervalMillis(zone) > 0L)
        assertEquals(
            Priority.PRIORITY_BALANCED_POWER_ACCURACY,
            MonitoringPolicy.priority(zone),
        )
    }

    @Test
    fun `zones follow distance thresholds`() {
        assertEquals(
            GeoAlarmService.MonitoringZone.MID,
            MonitoringPolicy.zoneFor(3_000f),
        )
        assertEquals(
            GeoAlarmService.MonitoringZone.NEAR,
            MonitoringPolicy.zoneFor(1_500f),
        )
    }

    @Test
    fun `near zone uses high accuracy and shortest interval`() {
        assertEquals(
            Priority.PRIORITY_HIGH_ACCURACY,
            MonitoringPolicy.priority(GeoAlarmService.MonitoringZone.NEAR),
        )
        assertTrue(
            MonitoringPolicy.updateIntervalMillis(GeoAlarmService.MonitoringZone.NEAR) <
                MonitoringPolicy.updateIntervalMillis(GeoAlarmService.MonitoringZone.FAR),
        )
    }
}
