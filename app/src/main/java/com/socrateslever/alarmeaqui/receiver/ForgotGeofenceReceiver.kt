package com.socrateslever.alarmeaqui.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.socrateslever.alarmeaqui.GeoAlarmApplication
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.service.ForgotGeofenceManager
import com.socrateslever.alarmeaqui.service.RingingService
import com.socrateslever.alarmeaqui.time.TimeScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Saiu de casa com item ligado: toca e desmarca para não repetir. */
class ForgotGeofenceReceiver : BroadcastReceiver() {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        if (event.geofenceTransition != Geofence.GEOFENCE_TRANSITION_EXIT) return
        val ids = event.triggeringGeofences
            ?.mapNotNull { ForgotGeofenceManager.itemIdFromRequestId(it.requestId) }
            .orEmpty()
        if (ids.isEmpty()) return
        val pending = goAsync()
        scope.launch {
            val app = context.applicationContext as GeoAlarmApplication
            val repository = app.timeRepository
            for (id in ids) {
                val item = repository.getForgotItem(id) ?: continue
                if (!item.isOn) continue
                // Desmarca antes de tocar: um aviso por saída.
                repository.updateForgotItem(item.copy(isOn = false))
                repository.runningCountdownsOnce()
                    .filter { it.forgotItemId == item.id }
                    .forEach { countdown ->
                        repository.updateCountdown(countdown.copy(isRunning = false))
                        TimeScheduler(context).cancelCountdown(countdown.id)
                    }
                TimeAlarmReceiver.startRinging(
                    context,
                    RingingService.KIND_FORGOT,
                    item.id,
                    item.name,
                    context.getString(R.string.forgot_left_home),
                )
            }
            ForgotGeofenceManager(context).syncAll()
            pending.finish()
        }
    }
}
