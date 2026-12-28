package com.socrateslever.alarmeaqui.home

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
import com.socrateslever.alarmeaqui.receiver.HomeGeofenceReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Cercas de chegar/sair das regras da Casa: reaproveita o mesmo
 * mecanismo de cercas do "esqueci ligado" — quem vigia é o sistema,
 * sem GPS contínuo nosso.
 */
class HomeGeofenceManager(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    companion object {
        private const val TAG = "HomeGeofence"
        private const val PREFIX = "home_rule_"
        fun requestId(ruleId: String): String = PREFIX + ruleId
        fun ruleIdFromRequestId(requestId: String): String? =
            requestId.removePrefix(PREFIX).takeIf { requestId.startsWith(PREFIX) }

        fun hasBackgroundLocation(context: Context): Boolean {
            val fine = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            val background = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            return fine && background
        }
    }

    private fun pendingIntent(): PendingIntent {
        val intent = Intent(appContext, HomeGeofenceReceiver::class.java)
        return PendingIntent.getBroadcast(
            appContext, 41, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    /** Reaplica as cercas das regras reais ligadas de chegar/sair. */
    fun syncAll() {
        scope.launch {
            val repository = (appContext as GeoAlarmApplication).homeRepository
            val rules = runCatching { repository.enabledRealRules() }
                .getOrDefault(emptyList())
                .filter {
                    it.kind == HomeRuleKind.AO_CHEGAR.name ||
                        it.kind == HomeRuleKind.AO_SAIR.name
                }
                .filter { it.latitude != 0.0 || it.longitude != 0.0 }
            val connected = TuyaCredentialStore(appContext).hasCredentials()
            val client = LocationServices.getGeofencingClient(appContext)
            client.removeGeofences(pendingIntent()).addOnCompleteListener {
                if (rules.isEmpty() || !connected) return@addOnCompleteListener
                if (!hasBackgroundLocation(appContext)) {
                    Log.w(TAG, "Sem localização em segundo plano para as cercas da Casa")
                    return@addOnCompleteListener
                }
                addGeofences(rules.map {
                    GeofenceSpec(
                        id = it.id,
                        latitude = it.latitude,
                        longitude = it.longitude,
                        radiusMeters = it.radiusMeters,
                        enter = it.kind == HomeRuleKind.AO_CHEGAR.name,
                    )
                })
            }
        }
    }

    private data class GeofenceSpec(
        val id: String,
        val latitude: Double,
        val longitude: Double,
        val radiusMeters: Double,
        val enter: Boolean,
    )

    @SuppressLint("MissingPermission")
    private fun addGeofences(specs: List<GeofenceSpec>) {
        val geofences = specs.map { spec ->
            Geofence.Builder()
                .setRequestId(requestId(spec.id))
                .setCircularRegion(
                    spec.latitude, spec.longitude, spec.radiusMeters.toFloat(),
                )
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setNotificationResponsiveness(0)
                .setTransitionTypes(
                    if (spec.enter) {
                        Geofence.GEOFENCE_TRANSITION_ENTER
                    } else {
                        Geofence.GEOFENCE_TRANSITION_EXIT
                    },
                )
                .build()
        }
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(0)
            .addGeofences(geofences)
            .build()
        LocationServices.getGeofencingClient(appContext)
            .addGeofences(request, pendingIntent())
            .addOnSuccessListener { Log.d(TAG, "Cercas da Casa ativas: ${specs.size}") }
            .addOnFailureListener { Log.e(TAG, "Falha nas cercas da Casa", it) }
    }
}
