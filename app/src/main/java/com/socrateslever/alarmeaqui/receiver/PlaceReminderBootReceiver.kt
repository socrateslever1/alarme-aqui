package com.socrateslever.alarmeaqui.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.socrateslever.alarmeaqui.GeoAlarmApplication
import com.socrateslever.alarmeaqui.service.PlaceReminderGeofenceManager

class PlaceReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext as GeoAlarmApplication
        PlaceReminderGeofenceManager(context, app.placeReminderRepository).syncEnabledReminders()
    }
}
