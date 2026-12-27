package com.socrateslever.alarmeaqui.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.socrateslever.alarmeaqui.service.GeoAlarmService

/**
 * After a reboot, ask the service to restore monitoring for the alarm that
 * is still enabled in the database. The service stops itself when there is
 * no enabled alarm.
 */
class ActiveAlarmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val serviceIntent = Intent(context, GeoAlarmService::class.java).apply {
            action = GeoAlarmService.ACTION_RESTORE
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        }.onFailure { error ->
            // Foreground-service background-start restrictions may block this
            // on some devices; opening the app restores monitoring as well.
            Log.w("ActiveAlarmBootReceiver", "Restore start blocked", error)
        }
    }
}
