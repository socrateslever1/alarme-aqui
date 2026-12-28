package com.socrateslever.alarmeaqui.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.socrateslever.alarmeaqui.GeoAlarmApplication
import com.socrateslever.alarmeaqui.receiver.ForgotGeofenceReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Cerca de saída do "esqueci ligado": item marcado ligado em casa;
 * ao sair do raio, a cerca dispara e o toque avisa. Sem monitoramento
 * contínuo de GPS — quem vigia é a cerca do sistema.
 */
class ForgotGeofenceManager(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    companion object {
        private const val TAG = "ForgotGeofence"
        private const val PREFIX = "forgot_"
        fun requestId(itemId: String): String = PREFIX + itemId
        fun itemIdFromRequestId(requestId: String): String? =
            requestId.removePrefix(PREFIX).takeIf { requestId.startsWith(PREFIX) }
    }

    private fun hasPermissions(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val background = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine && background
    }

    private fun pendingIntent(): PendingIntent {
        val intent = Intent(appContext, ForgotGeofenceReceiver::class.java)
        return PendingIntent.getBroadcast(
            appContext, 31, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    /** Reaplica as cercas de todos os itens ligados. */
    fun syncAll() {
        scope.launch {
            val repository = (appContext as GeoAlarmApplication).timeRepository
            val items = runCatching { repository.onForgotItems() }
                .getOrDefault(emptyList())
            val client = LocationServices.getGeofencingClient(appContext)
            client.removeGeofences(pendingIntent()).addOnCompleteListener {
                if (items.isEmpty() || !hasPermissions()) {
                    if (items.isNotEmpty()) {
                        Log.w(TAG, "Sem permissão de localização em segundo plano")
                    }
                    return@addOnCompleteListener
                }
                addGeofences(items.map {
                    Triple(it.id, it.homeLatitude to it.homeLongitude, it.exitRadiusMeters)
                })
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun addGeofences(items: List<Triple<String, Pair<Double, Double>, Double>>) {
        val geofences = items.map { (id, home, radius) ->
            Geofence.Builder()
                .setRequestId(requestId(id))
                .setCircularRegion(home.first, home.second, radius.toFloat())
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setNotificationResponsiveness(0)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_EXIT)
                .build()
        }
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(0)
            .addGeofences(geofences)
            .build()
        LocationServices.getGeofencingClient(appContext)
            .addGeofences(request, pendingIntent())
            .addOnSuccessListener { Log.d(TAG, "Cercas de saída ativas: ${items.size}") }
            .addOnFailureListener { Log.e(TAG, "Falha nas cercas de saída", it) }
    }
}
