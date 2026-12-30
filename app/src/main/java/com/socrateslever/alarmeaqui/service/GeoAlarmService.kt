package com.socrateslever.alarmeaqui.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.socrateslever.alarmeaqui.ArrivalAlarmActivity
import com.socrateslever.alarmeaqui.RingActivity
import com.socrateslever.alarmeaqui.trip.DangerMonitor
import com.socrateslever.alarmeaqui.trip.DangerZone
import com.socrateslever.alarmeaqui.trip.ItineraryLogic
import com.socrateslever.alarmeaqui.trip.TripIntentCodec
import com.socrateslever.alarmeaqui.trip.TripStop
import com.socrateslever.alarmeaqui.trip.haversineMeters
import androidx.core.app.NotificationCompat
import com.socrateslever.alarmeaqui.GeoAlarmApplication
import com.socrateslever.alarmeaqui.MainActivity
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.DistanceUnitPreference
import com.socrateslever.alarmeaqui.utils.AudioUtils
import com.socrateslever.alarmeaqui.utils.DistanceFormatter
import com.socrateslever.alarmeaqui.utils.DistanceUnitResolver
import com.socrateslever.alarmeaqui.utils.HyperIslandHelper
import com.socrateslever.alarmeaqui.utils.WakeLocker
import com.socrateslever.alarmeaqui.widget.GeoAlarmGlanceWidget
import com.socrateslever.alarmeaqui.widget.GeoAlarmWidgetRuntimeStore
import androidx.glance.appwidget.updateAll
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import android.os.Handler
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class GeoAlarmService : Service() {

    companion object {
        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"
        const val ACTION_TEST = "ACTION_TEST"
        const val ACTION_RESTORE = "ACTION_RESTORE"
        const val ACTION_GEOFENCE_TRIGGERED = "ACTION_GEOFENCE_TRIGGERED"
        const val ACTION_NOTIFICATION_DISMISSED = "ACTION_NOTIFICATION_DISMISSED"
        const val ACTION_WARNING_GEOFENCE_TRIGGERED = "ACTION_WARNING_GEOFENCE_TRIGGERED"
        const val ACTION_SKIP_STOP = "ACTION_SKIP_STOP"
        const val ACTION_SILENCE_DANGER = "ACTION_SILENCE_DANGER"
        const val ACTION_CONTINUE_AFTER_STOP = "ACTION_CONTINUE_AFTER_STOP"

        // Output Actions
        const val ACTION_CANCEL_ALARM =
            "ACTION_CANCEL_ALARM" // User clicked "Cancel" on notification
        const val EXTRA_ALARM_ID = "EXTRA_ALARM_ID"
        const val EXTRA_NAME = "EXTRA_NAME"
        const val EXTRA_DEST_LAT = "EXTRA_DEST_LAT"
        const val EXTRA_DEST_LNG = "EXTRA_DEST_LNG"
        const val EXTRA_RADIUS = "EXTRA_RADIUS"
        const val EXTRA_START_LAT = "EXTRA_START_LAT"
        const val EXTRA_START_LNG = "EXTRA_START_LNG"
        const val EXTRA_ITINERARY_ID = "EXTRA_ITINERARY_ID"
        const val EXTRA_STOPS = "EXTRA_STOPS"
        const val EXTRA_DANGER_ID = "EXTRA_DANGER_ID"

        // UI Update Broadcast
        const val ACTION_PROGRESS_UPDATE = "com.socrateslever.alarmeaqui.ACTION_PROGRESS_UPDATE"
        const val EXTRA_PROGRESS = "EXTRA_PROGRESS"
        const val EXTRA_REMAINING_DISTANCE = "EXTRA_REMAINING_DISTANCE"
        const val EXTRA_CURRENT_LAT = "EXTRA_CURRENT_LAT"
        const val EXTRA_CURRENT_LNG = "EXTRA_CURRENT_LNG"
        const val EXTRA_SPEED_MPS = "EXTRA_SPEED_MPS"
        const val EXTRA_CANCEL_SOURCE = "EXTRA_CANCEL_SOURCE"
        const val EXTRA_STOP_INDEX = "EXTRA_STOP_INDEX"
        const val EXTRA_STOP_TOTAL = "EXTRA_STOP_TOTAL"
        const val EXTRA_STOP_NAME = "EXTRA_STOP_NAME"
        const val EXTRA_NEXT_STOP_NAME = "EXTRA_NEXT_STOP_NAME"
        const val EXTRA_FINAL_STOP_NAME = "EXTRA_FINAL_STOP_NAME"
        const val EXTRA_DANGER_NAME = "EXTRA_DANGER_NAME"
        const val EXTRA_DANGER_DISTANCE = "EXTRA_DANGER_DISTANCE"
        const val CANCEL_SOURCE_ARRIVAL_TURN_OFF = "CANCEL_SOURCE_ARRIVAL_TURN_OFF"

        private const val LIVE_UPDATE_NOTIFICATION_ID = 1
        private const val DANGER_NOTIFICATION_ID = 43
        private const val STOP_NOTIFICATION_ID = 44
        /** Toque da parada intermediária para sozinho depois disso. */
        private const val STOP_RING_MILLIS = 45_000L
        private const val CHANNEL_ID = "geo_alarm_channel"

        // Distance thresholds for adaptive monitoring
        const val FAR_DISTANCE_THRESHOLD = 5000f   // > 5km: Geofence only (power saving)
        const val NEAR_DISTANCE_THRESHOLD = 2000f  // <= 2km: High accuracy GPS

        // GPS update intervals
        const val MID_UPDATE_INTERVAL = 60_000L   // 1 minute for 2-5km range
        const val NEAR_UPDATE_INTERVAL = 15_000L  // 15 seconds for <= 2km range

        // Geofence IDs
        const val GEOFENCE_DESTINATION_ID = "dest_geofence"
        const val GEOFENCE_WARNING_ID = "warning_5km_geofence"
        private const val FRESH_FIX_TIMEOUT_MS = 20_000L
    }

    // Monitoring zones for adaptive tracking
    enum class MonitoringZone { FAR, MID, NEAR }

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var geofencingClient: GeofencingClient
    private var locationCallback: LocationCallback? = null

    private val settingsRepository by lazy { (application as GeoAlarmApplication).settingsRepository }
    private val repository by lazy { (application as GeoAlarmApplication).repository }
    private val tripRepository by lazy {
        (application as GeoAlarmApplication).tripRepository
    }
    private var isServiceRunning = false
    private var currentZone = MonitoringZone.FAR
    private var distanceUnitPreference = DistanceUnitPreference.AUTO
    private var latestProgress = 0
    private var latestRemainingDistance = -1
    private var latestLatitude: Double? = null
    private var latestLongitude: Double? = null
    private var latestSpeedMps: Float? = null

    // Alarm Data
    private var alarmName: String = "Alarm"
    private var alarmId: String = ""
    private var destLat: Double = 0.0
    private var destLng: Double = 0.0
    private var radius: Double = 100.0
    private var startLat: Double = 0.0
    private var startLng: Double = 0.0

    private var totalDistance: Float = 0f
    private var isArrived = false

    private var vibrator: Vibrator? = null
    private var mediaPlayer: MediaPlayer? = null
    private var serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private val geofenceActionMutex = Mutex()
    private var testJob: Job? = null  // For test mode

    // Roteiro com paradas (vazio = alarme simples, comportamento de sempre)
    private var itineraryId: String = ""
    private var stops: List<TripStop> = emptyList()
    private var stopIndex: Int = 0
    private var stopRingJob: Job? = null
    private var stopMediaPlayer: MediaPlayer? = null

    // Perigos no caminho
    private val dangerMonitor = DangerMonitor()
    private var dangerZones: List<DangerZone> = emptyList()
    private var dangerZonesLoadedAt: Long = 0L
    private var alertingDanger: DangerMonitor.Alert? = null
    private var dangerToneJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        geofencingClient = LocationServices.getGeofencingClient(this)

        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION") getSystemService(VIBRATOR_SERVICE) as Vibrator
        }
        serviceScope.launch {
            settingsRepository.distanceUnitPreferenceFlow.collect { preference ->
                val changed = preference != distanceUnitPreference
                distanceUnitPreference = preference
                if (changed && isServiceRunning && !isArrived) {
                    updateNotificationForZone(
                        currentZone,
                        latestProgress,
                        latestRemainingDistance,
                    )
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isServiceRunning && !isArrived) {
            updateNotificationForZone(currentZone, latestProgress, latestRemainingDistance)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (GeoAlarmServiceStartPolicy.requiresImmediateForeground(intent?.action) && !isServiceRunning) {
            startForegroundService()
        }

        when (intent?.action) {
            null, ACTION_RESTORE -> restoreActiveAlarmOrStop()

            ACTION_START -> {
                ensureServiceScope()
                if (!isServiceRunning) {
                    itineraryId = intent.getStringExtra(EXTRA_ITINERARY_ID).orEmpty()
                    stops = TripIntentCodec.decode(intent.getStringExtra(EXTRA_STOPS))
                    stopIndex = 0
                    dangerMonitor.reset()
                    alertingDanger = null
                    val firstStop = stops.firstOrNull()
                    alarmId = intent.getStringExtra(EXTRA_ALARM_ID)
                        ?: itineraryId
                    alarmName = firstStop?.name
                        ?: intent.getStringExtra(EXTRA_NAME) ?: "GeoAlarm"
                    destLat = firstStop?.latitude
                        ?: intent.getDoubleExtra(EXTRA_DEST_LAT, 0.0)
                    destLng = firstStop?.longitude
                        ?: intent.getDoubleExtra(EXTRA_DEST_LNG, 0.0)
                    radius = firstStop?.radiusMeters
                        ?: intent.getDoubleExtra(EXTRA_RADIUS, 100.0)
                    startLat = intent.getDoubleExtra(EXTRA_START_LAT, 0.0)
                    startLng = intent.getDoubleExtra(EXTRA_START_LNG, 0.0)

                    // totalDistance will be set on first GPS update
                    totalDistance = 0f
                    latestProgress = 0
                    latestRemainingDistance = -1
                    latestLatitude = null
                    latestLongitude = null
                    latestSpeedMps = null
                    isArrived = false

                    startForegroundService()
                    GeoAlarmWidgetRuntimeStore.saveProgress(this, 0, -1)
                    CoroutineScope(Dispatchers.IO).launch { GeoAlarmGlanceWidget().updateAll(this@GeoAlarmService) }
                    isServiceRunning = true
                    startSmartHybridMonitoring()
                }
            }

            ACTION_GEOFENCE_TRIGGERED -> {
                handleGeofenceAction(ACTION_GEOFENCE_TRIGGERED)
            }

            ACTION_WARNING_GEOFENCE_TRIGGERED -> {
                handleGeofenceAction(ACTION_WARNING_GEOFENCE_TRIGGERED)
            }

            ACTION_NOTIFICATION_DISMISSED -> {
                if (isServiceRunning) {
                    if (isArrived) {
                        // Arrival notification dismissed, re-push it so user can turn off vibration/ringtone
                        updateForegroundNotification(buildArrivalNotification())
                    } else {
                        // Zone notification dismissed, restore foreground service
                        startForegroundService()
                    }
                }
                WakeLocker.release()
            }

            ACTION_STOP -> {
                cleanUpAndStop(
                    intent.getStringExtra(EXTRA_ALARM_ID).orEmpty().ifEmpty { alarmId }
                )
            }

            ACTION_SKIP_STOP -> skipCurrentStop()

            ACTION_CONTINUE_AFTER_STOP -> stopStopRing()

            ACTION_SILENCE_DANGER -> {
                val dangerId = intent.getStringExtra(EXTRA_DANGER_ID).orEmpty()
                    .ifEmpty { alertingDanger?.zone?.id.orEmpty() }
                silenceDanger(dangerId)
            }

            ACTION_TEST -> {
                ensureServiceScope()
                if (!isServiceRunning) {
                    alarmId = intent.getStringExtra(EXTRA_ALARM_ID) ?: "test"
                    alarmName = intent.getStringExtra(EXTRA_NAME) ?: "Test Alarm"
                    destLat = 0.0
                    destLng = 0.0
                    radius = 100.0
                    startLat = 0.0
                    startLng = 0.0
                    totalDistance = 1000f

                    startForegroundService()
                    isServiceRunning = true

                    // Simulate progress updates and arrival after 10 seconds
                    testJob = serviceScope.launch {
                        for (i in 1..10) {
                            delay(1000)
                            val progress = i * 10
                            val remaining = ((10 - i) * 100)
                            if (remaining <= 0) {
                                isArrived = true
                                triggerArrival()
                                return@launch
                            }
                            broadcastProgress(progress, remaining)
                            
                            // Update notification with progress
                            val zone = when {
                                progress < 30 -> MonitoringZone.FAR
                                progress < 70 -> MonitoringZone.MID
                                else -> MonitoringZone.NEAR
                            }
                            updateNotificationForZone(zone, progress, remaining)
                        }
                    }
                }
            }
        }
        return START_STICKY
    }

    private fun ensureServiceScope() {
        if (!serviceScope.isActive) {
            serviceScope = CoroutineScope(Dispatchers.Main + Job())
        }
    }

    /**
     * After reboot, app update or process death the alarm may still be
     * enabled in the database with nobody monitoring it. Restore monitoring
     * for the single enabled alarm, or stop instead of running as a zombie.
     */
    private fun restoreActiveAlarmOrStop() {
        if (isServiceRunning) return
        ensureServiceScope()
        // Started via startForegroundService: must go foreground immediately,
        // even if we then find no enabled alarm and stop.
        startForegroundService()
        serviceScope.launch {
            val restored = withContext(Dispatchers.IO) {
                runCatching { restoreTargetFromDb() }
                    .onFailure { error ->
                        Log.e("GeoAlarmService", "Failed to restore active alarm", error)
                    }.getOrDefault(false)
            }
            if (!restored) {
                cleanUpAndStop(alarmId)
                return@launch
            }
            if (isServiceRunning) return@launch
            startLat = 0.0
            startLng = 0.0
            totalDistance = 0f
            isArrived = false
            startForegroundService()
            isServiceRunning = true
            startSmartHybridMonitoring()
        }
    }

    /**
     * Recarrega do banco o que estava sendo monitorado: primeiro o
     * roteiro ativo (parada atual), senão o alarme simples ligado —
     * exatamente o comportamento de sempre para um destino só.
     */
    private suspend fun restoreTargetFromDb(): Boolean {
        val activeItinerary = tripRepository.getActiveItinerary()
        if (activeItinerary != null) {
            val itineraryStops = tripRepository.stopsOf(activeItinerary.id)
                .map {
                    TripStop(it.id, it.name, it.latitude, it.longitude, it.radiusMeters)
                }
            if (itineraryStops.isNotEmpty()) {
                itineraryId = activeItinerary.id
                stops = itineraryStops
                stopIndex = activeItinerary.currentStopIndex
                    .coerceIn(0, itineraryStops.lastIndex)
                val stop = itineraryStops[stopIndex]
                alarmId = activeItinerary.id
                alarmName = stop.name
                destLat = stop.latitude
                destLng = stop.longitude
                radius = stop.radiusMeters
                return true
            }
        }
        val activeAlarm = GeoAlarmServiceStartPolicy.selectActiveAlarm(
            repository.getAllAlarmsOneShot()
        ) ?: return false
        itineraryId = ""
        stops = emptyList()
        stopIndex = 0
        alarmId = activeAlarm.id
        alarmName = activeAlarm.name
        destLat = activeAlarm.latitude
        destLng = activeAlarm.longitude
        radius = activeAlarm.radius
        return true
    }

    private fun handleGeofenceAction(action: String) {
        serviceScope.launch {
            geofenceActionMutex.withLock {
                if (!isServiceRunning) {
                    val restored = withContext(Dispatchers.IO) {
                        runCatching { restoreTargetFromDb() }
                            .onFailure { error ->
                                Log.e(
                                    "GeoAlarmService",
                                    "Failed to restore active alarm",
                                    error,
                                )
                            }.getOrDefault(false)
                    }
                    if (!restored) {
                        Log.w(
                            "GeoAlarmService",
                            "Ignoring stale geofence action because there is no unique active alarm",
                        )
                        cleanUpAndStop(alarmId)
                        return@withLock
                    }

                    isServiceRunning = true

                    // Replace the temporary foreground notification with restored alarm details.
                    startForegroundService()
                }

                when (action) {
                    ACTION_GEOFENCE_TRIGGERED -> {
                        if (!isArrived) {
                            if (stops.isNotEmpty() && stopIndex < stops.lastIndex) {
                                advanceToStop(stopIndex + 1, ring = true)
                            } else {
                                isArrived = true
                                triggerArrival()
                            }
                        }
                    }

                    ACTION_WARNING_GEOFENCE_TRIGGERED -> {
                        Log.d(
                            "GeoAlarmService",
                            "Warning geofence triggered, switching to MID zone",
                        )
                        if (!isArrived && currentZone == MonitoringZone.FAR) {
                            switchToZone(MonitoringZone.MID)
                        }
                    }
                }
            }
        }
    }

    private fun cleanUpAndStop(stoppedAlarmId: String) {
        isServiceRunning = false
        isArrived = false
        testJob?.cancel()
        stopStopRing()
        stopDangerAlert()
        if (itineraryId.isNotEmpty()) {
            val finishedItineraryId = itineraryId
            itineraryId = ""
            stops = emptyList()
            stopIndex = 0
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { tripRepository.deactivateItinerary(finishedItineraryId) }
            }
        }
        serviceScope.cancel()
        stopGpsUpdates()
        removeAllGeofences()
        vibrator?.cancel()
        mediaPlayer?.apply {
            if (isPlaying) stop()
            release()
        }
        mediaPlayer = null
        AudioUtils.abandonAudioFocus(this)
        WakeLocker.release()
        GeoAlarmWidgetRuntimeStore.clear(this)
        CoroutineScope(Dispatchers.IO).launch {
            GeoAlarmGlanceWidget().updateAll(this@GeoAlarmService)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        sendBroadcast(
            Intent(GeoAlarmContract.ACTION_ALARM_STOPPED).apply {
                setPackage(packageName)
                putExtra(EXTRA_ALARM_ID, stoppedAlarmId)
            }
        )
        stopSelf()
    }

    /**
     * Start the smart hybrid monitoring system:
     * 1. Always register destination geofence as "safety net"
     * 2. Register 5km warning geofence for FAR->MID transition
     * 3. Get initial location to determine starting zone
     */
    @SuppressLint("MissingPermission")
    private fun startSmartHybridMonitoring() {
        registerDestinationGeofence()
        registerWarningGeofence()

        // Seed the UI immediately: start position handed over by the UI,
        // then last known location, then a fresh fix. The old flow only
        // used lastLocation to pick a zone and never sent distance or
        // position to the screen, so far destinations looked like GPS
        // was searching forever.
        if (startLat != 0.0 || startLng != 0.0) {
            onLocationChanged(
                Location("seed").apply {
                    latitude = startLat
                    longitude = startLng
                    time = System.currentTimeMillis()
                },
            )
        }
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            if (location != null && isServiceRunning && !isArrived) {
                onLocationChanged(location)
            }
        }.addOnFailureListener { e ->
            Log.e("GeoAlarmService", "Failed to get last location", e)
        }

        // Fresh fix so a stale last location does not stick.
        val cancellation = CancellationTokenSource()
        Handler(Looper.getMainLooper()).postDelayed(
            { cancellation.cancel() },
            FRESH_FIX_TIMEOUT_MS,
        )
        fusedLocationClient.getCurrentLocation(
            Priority.PRIORITY_HIGH_ACCURACY,
            cancellation.token,
        ).addOnSuccessListener { location ->
            if (location != null && isServiceRunning && !isArrived) {
                onLocationChanged(location)
            } else if (latestLatitude == null && isServiceRunning) {
                // Nothing yet: make sure some zone is actively requesting.
                switchToZone(MonitoringZone.FAR)
            }
        }.addOnFailureListener { e ->
            Log.e("GeoAlarmService", "Fresh location fix failed", e)
            if (latestLatitude == null && isServiceRunning) {
                switchToZone(MonitoringZone.FAR)
            }
        }

        // Active updates from the start, whatever the distance.
        if (locationCallback == null) {
            switchToZone(currentZone)
        }
    }

    private fun determineZone(distance: Float): MonitoringZone =
        MonitoringPolicy.zoneFor(distance)

    /**
     * Switch to a new monitoring zone, updating GPS settings accordingly
     */
    private fun switchToZone(newZone: MonitoringZone) {
        if (newZone == currentZone && locationCallback != null) {
            return // Already in this zone with active monitoring
        }

        Log.d("GeoAlarmService", "Switching from $currentZone to $newZone")
        currentZone = newZone

        when (newZone) {
            MonitoringZone.FAR -> {
                // Low-frequency balanced updates keep distance/position
                // flowing to the screen; geofences remain the safety net.
                // (GPS fully off here was the stuck "searching" bug.)
                startGpsUpdates(
                    interval = MonitoringPolicy.updateIntervalMillis(newZone),
                    priority = MonitoringPolicy.priority(newZone),
                )
                updateNotificationForZone(
                    MonitoringZone.FAR,
                    latestProgress,
                    latestRemainingDistance,
                )
                broadcastProgress(latestProgress, latestRemainingDistance)
            }

            MonitoringZone.MID -> {
                startGpsUpdates(
                    interval = MonitoringPolicy.updateIntervalMillis(newZone),
                    priority = MonitoringPolicy.priority(newZone),
                )
            }

            MonitoringZone.NEAR -> {
                WakeLocker.acquire(this)
                startGpsUpdates(
                    interval = MonitoringPolicy.updateIntervalMillis(newZone),
                    priority = MonitoringPolicy.priority(newZone),
                )
            }
        }
    }

    /**
     * Update location request dynamically based on current distance
     */
    private fun updateLocationRequest(distance: Float) {
        val newZone = determineZone(distance)
        if (newZone != currentZone) {
            switchToZone(newZone)
        } else if (newZone == MonitoringZone.NEAR && !isArrived) {
            // Renew the 10-minute WakeLock while stuck near the destination.
            WakeLocker.acquire(this)
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerDestinationGeofence() {
        val geofence = Geofence.Builder().setRequestId(GEOFENCE_DESTINATION_ID)
            .setCircularRegion(destLat, destLng, radius.toFloat())
            .setExpirationDuration(Geofence.NEVER_EXPIRE).setNotificationResponsiveness(0)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER).build()

        val geofencingRequest =
            GeofencingRequest.Builder().setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
                .addGeofence(geofence).build()

        geofencingClient.addGeofences(geofencingRequest, getDestinationGeofencePendingIntent())
            .addOnSuccessListener {
                Log.d("GeoAlarmService", "Destination geofence added (radius: ${radius}m)")
            }.addOnFailureListener { e ->
                Log.e("GeoAlarmService", "Destination geofence failed", e)
            }
    }

    @SuppressLint("MissingPermission")
    private fun registerWarningGeofence() {
        val geofence = Geofence.Builder().setRequestId(GEOFENCE_WARNING_ID)
            .setCircularRegion(destLat, destLng, FAR_DISTANCE_THRESHOLD)
            .setExpirationDuration(Geofence.NEVER_EXPIRE).setNotificationResponsiveness(0)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER).build()

        val geofencingRequest =
            GeofencingRequest.Builder().setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
                .addGeofence(geofence).build()

        geofencingClient.addGeofences(geofencingRequest, getWarningGeofencePendingIntent())
            .addOnSuccessListener {
                Log.d("GeoAlarmService", "Warning geofence added (5km radius)")
            }.addOnFailureListener { e ->
                Log.e("GeoAlarmService", "Warning geofence failed", e)
            }
    }

    private fun getDestinationGeofencePendingIntent(): PendingIntent {
        val intent = Intent(this, GeofenceBroadcastReceiver::class.java).apply {
            action = ACTION_GEOFENCE_TRIGGERED
        }
        return PendingIntent.getBroadcast(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    private fun getWarningGeofencePendingIntent(): PendingIntent {
        val intent = Intent(this, GeofenceBroadcastReceiver::class.java).apply {
            action = ACTION_WARNING_GEOFENCE_TRIGGERED
        }
        return PendingIntent.getBroadcast(
            this,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    private fun removeAllGeofences() {
        if (::geofencingClient.isInitialized) {
            geofencingClient.removeGeofences(getDestinationGeofencePendingIntent())
            geofencingClient.removeGeofences(getWarningGeofencePendingIntent())
        }
    }

    @SuppressLint("MissingPermission")
    private fun startGpsUpdates(interval: Long, priority: Int) {
        // Stop any existing updates first
        stopGpsUpdates()

        val locationRequest =
            LocationRequest.Builder(priority, interval).setMinUpdateIntervalMillis(interval / 2)
                .setWaitForAccurateLocation(false).build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { location ->
                    onLocationChanged(location)
                }
            }
        }

        fusedLocationClient.requestLocationUpdates(
            locationRequest, locationCallback!!, Looper.getMainLooper()
        )

        Log.d("GeoAlarmService", "GPS updates started: interval=${interval}ms, priority=$priority")
    }

    private fun stopGpsUpdates() {
        locationCallback?.let {
            fusedLocationClient.removeLocationUpdates(it)
            locationCallback = null
            Log.d("GeoAlarmService", "GPS updates stopped")
        }
    }

    private fun calculateDistanceToDestination(location: Location): Float {
        val destLocation = Location("").apply {
            latitude = destLat
            longitude = destLng
        }
        return location.distanceTo(destLocation)
    }

    private fun onLocationChanged(location: Location) {
        latestLatitude = location.latitude
        latestLongitude = location.longitude
        latestSpeedMps = if (location.hasSpeed()) location.speed else null
        LocationDiagnosticsStore.save(this, location)
        val distanceToDest = calculateDistanceToDestination(location)
        val remainingDist = distanceToDest - radius.toFloat()
        val remainingMeters = remainingDist.toInt()

        if (!isArrived) {
            checkDangerZones(location)
        }

        if (remainingDist <= 0) {
            if (!isArrived && stops.isNotEmpty() && stopIndex < stops.lastIndex) {
                // Parada intermediária: toca e já segue para a próxima.
                advanceToStop(stopIndex + 1, ring = true)
                // Recalcula a distância para a nova parada neste mesmo fix.
                onLocationChanged(location)
                return
            }
            // Arrived!
            if (!isArrived) {
                isArrived = true
                triggerArrival()
            }
        } else {
            // Set totalDistance on first GPS update, or update if user moved further away
            if (totalDistance == 0f || remainingDist > totalDistance) {
                totalDistance = remainingDist
            }

            // Calculate progress
            val progressFraction = 1.0f - (remainingDist / totalDistance)
            val progressPercent = (progressFraction * 100).toInt().coerceIn(0, 100)

            Log.d(
                "GeoAlarmService",
                "Zone: $currentZone, Distance: ${distanceToDest.toInt()}m, Remaining: ${remainingMeters}m, Progress: $progressPercent%"
            )

            // Update zone based on current distance
            updateLocationRequest(remainingDist)

            // Update notification with progress
            updateNotificationForZone(currentZone, progressPercent, remainingMeters)

            // Broadcast to UI
            broadcastProgress(
                progressPercent,
                remainingMeters,
                currentLat = location.latitude,
                currentLng = location.longitude,
                speedMps = if (location.hasSpeed()) location.speed else null,
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun startForegroundService() {
        val notification = buildZoneNotification(
            currentZone,
            latestProgress,
            latestRemainingDistance,
        )
        updateForegroundNotification(notification)
    }

    @SuppressLint("MissingPermission")
    private fun updateForegroundNotification(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(LIVE_UPDATE_NOTIFICATION_ID, notification, FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(LIVE_UPDATE_NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotificationForZone(
        zone: MonitoringZone, progress: Int, remainingDistance: Int
    ) {
        if (isArrived) return

        currentZone = zone
        latestProgress = progress
        latestRemainingDistance = remainingDistance
        val notification = buildZoneNotification(zone, progress, remainingDistance)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(LIVE_UPDATE_NOTIFICATION_ID, notification)
    }


    // -----------------------------------------------------------------
    // Roteiro com paradas
    // -----------------------------------------------------------------

    private fun skipCurrentStop() {
        if (!isServiceRunning || isArrived) return
        val target = ItineraryLogic.skipTarget(stops, stopIndex) ?: return
        advanceToStop(target, ring = false)
        // Atualiza distância/notificação já para a nova parada.
        val lat = latestLatitude
        val lng = latestLongitude
        if (lat != null && lng != null) {
            onLocationChanged(
                Location("skip").apply {
                    latitude = lat
                    longitude = lng
                    time = System.currentTimeMillis()
                }
            )
        }
    }

    /**
     * Chegou (ou pulou) uma parada: aponta o monitoramento para a
     * próxima sem parar o serviço. Cercas refeitas para a nova parada,
     * progresso zerado para ela e índice guardado no banco.
     */
    private fun advanceToStop(nextIndex: Int, ring: Boolean) {
        val arrivedStop = stops.getOrNull(stopIndex)
        val nextStop = stops.getOrNull(nextIndex) ?: return
        stopIndex = nextIndex
        alarmName = nextStop.name
        destLat = nextStop.latitude
        destLng = nextStop.longitude
        radius = nextStop.radiusMeters
        totalDistance = 0f
        latestProgress = 0
        latestRemainingDistance = -1
        isArrived = false

        if (itineraryId.isNotEmpty()) {
            val id = itineraryId
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { tripRepository.setCurrentStopIndex(id, nextIndex) }
            }
        }

        // Cercas da parada nova (destino + aviso de 5 km).
        removeAllGeofences()
        registerDestinationGeofence()
        registerWarningGeofence()
        // Zona recalculada no próximo fix; garante GPS ativo já.
        if (locationCallback == null) {
            switchToZone(currentZone)
        }

        if (ring && arrivedStop != null) {
            ringForStop(arrivedStop, nextStop)
        }
        Log.d(
            "GeoAlarmService",
            "Roteiro: parada ${nextIndex + 1}/${stops.size} -> ${nextStop.name}",
        )
    }

    /**
     * Toque da parada intermediária: mesmo som de chegada no canal de
     * alarme, mas para sozinho e o monitoramento já segue para a
     * próxima parada. "Continuar" corta o toque na hora.
     */
    private fun ringForStop(arrivedStop: TripStop, nextStop: TripStop) {
        stopStopRing()
        vibrator?.vibrate(
            VibrationEffect.createWaveform(longArrayOf(0, 500, 200, 500), 0)
        )
        serviceScope.launch {
            val ringtoneSettings = settingsRepository.ringtoneSettingsFlow.first()
            if (ringtoneSettings.enabled) {
                stopMediaPlayer = AudioUtils.playRingtoneViaMedia(
                    this@GeoAlarmService,
                    ringtoneSettings.ringtoneUri,
                )
            }
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(
            STOP_NOTIFICATION_ID,
            buildStopNotification(arrivedStop, nextStop),
        )
        WakeLocker.acquire(this)
        stopRingJob = serviceScope.launch {
            delay(STOP_RING_MILLIS)
            stopStopRing()
        }
    }

    private fun stopStopRing() {
        stopRingJob?.cancel()
        stopRingJob = null
        stopMediaPlayer?.apply {
            if (isPlaying) stop()
            release()
        }
        stopMediaPlayer = null
        if (!isArrived) {
            vibrator?.cancel()
        }
        runCatching {
            getSystemService(NotificationManager::class.java)
                .cancel(STOP_NOTIFICATION_ID)
        }
    }

    private fun buildStopNotification(
        arrivedStop: TripStop,
        nextStop: TripStop,
    ): Notification {
        val continueIntent = Intent(this, GeoAlarmService::class.java).apply {
            action = ACTION_CONTINUE_AFTER_STOP
        }
        val continuePending = PendingIntent.getService(
            this, 21, continueIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val contentIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this, 22, contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                getString(R.string.itinerary_stop_arrived_title, arrivedStop.name)
            )
            .setContentText(
                getString(R.string.itinerary_next_stop_text, nextStop.name)
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .addAction(0, getString(R.string.itinerary_continue), continuePending)
            .build()
    }

    // -----------------------------------------------------------------
    // Perigo no caminho
    // -----------------------------------------------------------------

    private fun checkDangerZones(location: Location) {
        val now = System.currentTimeMillis()
        if (now - dangerZonesLoadedAt > 60_000L) {
            dangerZonesLoadedAt = now
            CoroutineScope(Dispatchers.IO).launch {
                // Perigos compartilhados da região entram no cache e
                // avisam igual aos meus; sem internet, vale o cache.
                runCatching {
                    tripRepository.syncSharedDangers(
                        location.latitude, location.longitude,
                    )
                }
                val zones = runCatching { tripRepository.activeDangerZones() }
                    .getOrDefault(emptyList())
                withContext(Dispatchers.Main) { dangerZones = zones }
            }
        }
        if (dangerZones.isEmpty()) return
        val alerts = dangerMonitor.evaluate(
            dangerZones, location.latitude, location.longitude,
        )
        // Atualiza a distância do aviso em andamento para a tela.
        alertingDanger?.let { current ->
            val distance = haversineMeters(
                location.latitude, location.longitude,
                current.zone.latitude, current.zone.longitude,
            )
            if (!dangerMonitor.isAlerting(current.zone.id)) {
                alertingDanger = null
            } else {
                alertingDanger = current.copy(distanceMeters = distance)
            }
        }
        alerts.firstOrNull()?.let { alert -> triggerDangerAlert(alert) }
    }

    /**
     * Alerta forte e distinto da chegada: apitos secos no canal de
     * alarme, vibração própria e tela clara com o nome e a distância.
     */
    private fun triggerDangerAlert(alert: DangerMonitor.Alert) {
        alertingDanger = alert
        vibrator?.vibrate(
            VibrationEffect.createWaveform(
                longArrayOf(0, 180, 120, 180, 120, 500), 0,
            )
        )
        dangerToneJob?.cancel()
        dangerToneJob = serviceScope.launch {
            repeat(6) {
                AudioUtils.playDangerTone(this@GeoAlarmService)
                delay(1_600L)
            }
            AudioUtils.stopDangerTone()
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(DANGER_NOTIFICATION_ID, buildDangerNotification(alert))
        WakeLocker.acquire(this)
        broadcastProgress(latestProgress, latestRemainingDistance)
        Log.d("GeoAlarmService", "Perigo à frente: ${alert.zone.name}")
    }

    private fun silenceDanger(dangerId: String) {
        if (dangerId.isNotEmpty()) {
            dangerMonitor.silence(dangerId)
        }
        if (alertingDanger?.zone?.id == dangerId || dangerId.isEmpty()) {
            alertingDanger = null
        }
        stopDangerAlert()
        broadcastProgress(latestProgress, latestRemainingDistance)
    }

    private fun stopDangerAlert() {
        dangerToneJob?.cancel()
        dangerToneJob = null
        AudioUtils.stopDangerTone()
        if (!isArrived && stopMediaPlayer == null) {
            vibrator?.cancel()
        }
        runCatching {
            getSystemService(NotificationManager::class.java)
                .cancel(DANGER_NOTIFICATION_ID)
        }
    }

    private fun buildDangerNotification(alert: DangerMonitor.Alert): Notification {
        val distanceText = DistanceFormatter.format(
            context = this,
            distanceMeters = alert.distanceMeters,
            system = DistanceUnitResolver.resolve(this, distanceUnitPreference),
            locale = resources.configuration.locales[0],
        )
        val title = getString(R.string.danger_ahead_title)
        val text = getString(
            R.string.danger_ahead_text, alert.zone.name, distanceText,
        )
        val fullScreenIntent = Intent(this, RingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(RingingService.EXTRA_KIND, RingActivity.KIND_DANGER)
            putExtra(RingingService.EXTRA_ID, alert.zone.id)
            putExtra(RingingService.EXTRA_TITLE, title)
            putExtra(RingingService.EXTRA_SUBTITLE, text)
        }
        val fullScreenPending = PendingIntent.getActivity(
            this, 23, fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val silenceIntent = Intent(this, GeoAlarmService::class.java).apply {
            action = ACTION_SILENCE_DANGER
            putExtra(EXTRA_DANGER_ID, alert.zone.id)
        }
        val silencePending = PendingIntent.getService(
            this, 24, silenceIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(fullScreenPending)
            .setFullScreenIntent(fullScreenPending, true)
            .setAutoCancel(true)
            .addAction(
                0, getString(R.string.danger_silence_this), silencePending,
            )
            .build()
    }

    private fun triggerArrival() {
        // Stop GPS updates
        stopGpsUpdates()

        // Broadcast Arrival State (100% progress, 0 distance)
        broadcastProgress(100, 0)

        // Vibrate
        val vibrationPattern = longArrayOf(0, 500, 200, 500) // wait 0, vib 500, sleep 200, vib 500
        vibrator?.vibrate(
            VibrationEffect.createWaveform(
                vibrationPattern,
                0,
            )
        ) // 0 means repeat at index 0

        // Play the alarm sound on the alarm stream: rings even on
        // silent/vibrate, with or without headphones, alongside vibration.
        serviceScope.launch {
            val ringtoneSettings = settingsRepository.ringtoneSettingsFlow.first()
            if (ringtoneSettings.enabled) {
                mediaPlayer = AudioUtils.playRingtoneViaMedia(
                    this@GeoAlarmService,
                    ringtoneSettings.ringtoneUri,
                )
                Log.d("GeoAlarmService", "Playing arrival alarm sound")
            } else {
                Log.d("GeoAlarmService", "Alarm sound disabled in settings, vibration only")
            }
        }

        updateForegroundNotification(buildArrivalNotification())

        // Use WakeLock to turn screen on if possible
        WakeLocker.acquire(this)
    }

    @SuppressLint("StringFormatInvalid")
    private fun buildZoneNotification(
        zone: MonitoringZone, progress: Int, remainingDistance: Int
    ): Notification {
        val cancelIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            action = ACTION_CANCEL_ALARM
            putExtra(EXTRA_ALARM_ID, alarmId)
        }
        val cancelPendingIntent = PendingIntent.getActivity(
            this,
            0,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val deleteIntent = Intent(this, GeoAlarmService::class.java).apply {
            action = ACTION_NOTIFICATION_DISMISSED
        }
        val deletePendingIntent = PendingIntent.getService(
            this,
            0,
            deleteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val contentIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            1,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val progressStyle = NotificationCompat.ProgressStyle()
        val builder =
            NotificationCompat.Builder(this, CHANNEL_ID).setSmallIcon(R.drawable.ic_notification)
                .setOnlyAlertOnce(true).setOngoing(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC) // Show on lock screen
                .setCategory(NotificationCompat.CATEGORY_NAVIGATION) // Treat as navigation/live activity
                .setRequestPromotedOngoing(true)
                .setContentIntent(contentPendingIntent).setDeleteIntent(deletePendingIntent)
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    getString(R.string.notification_cancel),
                    cancelPendingIntent,
                )

        val distanceUnitSystem = DistanceUnitResolver.resolve(this, distanceUnitPreference)
        val displayLocale = resources.configuration.locales[0]
        val formattedRemainingDistance = DistanceFormatter.format(
            context = this,
            distanceMeters = remainingDistance.toDouble(),
            system = distanceUnitSystem,
            locale = displayLocale,
        )
        val formattedFarThreshold = getString(
            R.string.distance_greater_than,
            DistanceFormatter.format(
                context = this,
                distanceMeters = FAR_DISTANCE_THRESHOLD.toDouble(),
                system = distanceUnitSystem,
                locale = displayLocale,
            ),
        )

        when (zone) {
            MonitoringZone.FAR -> {
                if (remainingDistance > 0) {
                    progressStyle.setProgress(progress)
                    builder.setProgress(100, progress, false)
                        .setContentTitle(getString(R.string.notification_title))
                        .setContentText(
                            getString(
                                R.string.notification_distance,
                                formattedRemainingDistance,
                                progress,
                            )
                        ).setSubText(getString(R.string.notification_power_saving))
                        .setShortCriticalText(formattedRemainingDistance)
                } else {
                    progressStyle.setProgressIndeterminate(true)
                    builder.setProgress(0, 0, true)
                        .setContentTitle(getString(R.string.notification_title))
                        .setContentText(getString(R.string.notification_power_saving))
                        .setShortCriticalText(formattedFarThreshold)
                }
            }

            MonitoringZone.MID -> {
                progressStyle.setProgress(progress)
                builder.setProgress(100, progress, false)
                    .setContentTitle(getString(R.string.notification_title))
                    .setContentText(
                        getString(
                            R.string.notification_distance,
                            formattedRemainingDistance,
                            progress,
                        )
                    ).setSubText(getString(R.string.notification_balanced))
                    .setShortCriticalText("$progress%")
            }

            MonitoringZone.NEAR -> {
                progressStyle.setProgress(progress)
                builder.setProgress(100, progress, false)
                    .setContentTitle(getString(R.string.notification_title))
                    .setContentText(
                        getString(
                            R.string.notification_distance,
                            formattedRemainingDistance,
                            progress,
                        )
                    ).setSubText(getString(R.string.notification_high_accuracy))
                    .setShortCriticalText("$progress%")
            }
        }
        builder.setStyle(progressStyle)

        // Apply Xiaomi HyperOS Dynamic Island extras if supported
        HyperIslandHelper.applyProgressExtras(
            this,
            builder,
            progress,
            zone,
            cancelPendingIntent,
            formattedRemainingDistance,
        )

        val notification = builder.build()
        logPromotedOngoingEligibility(notification)
        return notification
    }

    private fun buildArrivalNotification(): Notification {
        val turnOffIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            action = ACTION_CANCEL_ALARM
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_CANCEL_SOURCE, CANCEL_SOURCE_ARRIVAL_TURN_OFF)
        }
        val turnOffPendingIntent = PendingIntent.getActivity(
            this,
            1,
            turnOffIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val showArrivalIntent = Intent(this, ArrivalAlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_ALARM_ID, alarmId)
        }
        val showArrivalPendingIntent = PendingIntent.getActivity(
            this,
            3,
            showArrivalIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // Delete intent for when notification is swiped away
        val deleteIntent = Intent(this, GeoAlarmService::class.java).apply {
            action = ACTION_NOTIFICATION_DISMISSED
        }
        val deletePendingIntent = PendingIntent.getService(
            this,
            2, // Different request code from zone notification
            deleteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notificationManager = getSystemService(NotificationManager::class.java)
        val canUseFullScreenIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            notificationManager.canUseFullScreenIntent()
        } else {
            true
        }
        Log.d("GeoAlarmService", "Arrival canUseFullScreenIntent=$canUseFullScreenIntent")

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_arrived_title))
            .setContentText(getString(R.string.notification_arrived_text))
            .setSmallIcon(R.drawable.ic_notification).setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM).addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.notification_turn_off),
                turnOffPendingIntent
            ).setOngoing(true).setOnlyAlertOnce(false)
            .setContentIntent(turnOffPendingIntent)
            .setDeleteIntent(deletePendingIntent)

        if (canUseFullScreenIntent) {
            builder.setFullScreenIntent(showArrivalPendingIntent, true)
        }

        // Apply Xiaomi HyperOS Dynamic Island extras if supported
        HyperIslandHelper.applyArrivalExtras(this, builder, turnOffPendingIntent)

        return builder.build()
    }

    private fun logPromotedOngoingEligibility(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val notificationManager = getSystemService(NotificationManager::class.java)
            Log.d(
                "GeoAlarmService",
                "Live Update promotable=${notification.hasPromotableCharacteristics()}, canPostPromoted=${notificationManager.canPostPromotedNotifications()}",
            )
        }
    }

    private fun broadcastProgress(
        progress: Int,
        remainingDistance: Int,
        currentLat: Double? = null,
        currentLng: Double? = null,
        speedMps: Float? = null,
    ) {
        GeoAlarmWidgetRuntimeStore.saveProgress(this, progress, remainingDistance)
        CoroutineScope(Dispatchers.IO).launch { GeoAlarmGlanceWidget().updateAll(this@GeoAlarmService) }
        val intent = Intent(ACTION_PROGRESS_UPDATE).apply {
            setPackage(packageName) // Explicitly set package for security and receiver matching
            putExtra(EXTRA_PROGRESS, progress)
            putExtra(EXTRA_REMAINING_DISTANCE, remainingDistance)
            (currentLat ?: latestLatitude)?.let { putExtra(EXTRA_CURRENT_LAT, it) }
            (currentLng ?: latestLongitude)?.let { putExtra(EXTRA_CURRENT_LNG, it) }
            (speedMps ?: latestSpeedMps)?.let { putExtra(EXTRA_SPEED_MPS, it) }
            if (stops.isNotEmpty()) {
                putExtra(EXTRA_STOP_INDEX, stopIndex)
                putExtra(EXTRA_STOP_TOTAL, stops.size)
                putExtra(EXTRA_STOP_NAME, stops.getOrNull(stopIndex)?.name)
                putExtra(
                    EXTRA_NEXT_STOP_NAME,
                    stops.getOrNull(stopIndex + 1)?.name,
                )
                putExtra(EXTRA_FINAL_STOP_NAME, stops.lastOrNull()?.name)
            }
            alertingDanger?.let { alert ->
                putExtra(EXTRA_DANGER_ID, alert.zone.id)
                putExtra(EXTRA_DANGER_NAME, alert.zone.name)
                putExtra(EXTRA_DANGER_DISTANCE, alert.distanceMeters)
            }
        }
        sendBroadcast(intent)
        Log.d("GeoAlarmService", "Broadcasting progress: $progress%, $remainingDistance m")
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceRunning = false
        stopStopRing()
        stopDangerAlert()
        stopGpsUpdates()
        removeAllGeofences()
        vibrator?.cancel()
        mediaPlayer?.apply {
            if (isPlaying) stop()
            release()
        }
        mediaPlayer = null
        AudioUtils.abandonAudioFocus(this)
        serviceScope.cancel() // Cancel all coroutines
        WakeLocker.release()
        GeoAlarmWidgetRuntimeStore.clear(this)
        CoroutineScope(Dispatchers.IO).launch { GeoAlarmGlanceWidget().updateAll(this@GeoAlarmService) }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
