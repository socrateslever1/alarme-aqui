package com.socrateslever.alarmeaqui.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration.ORIENTATION_LANDSCAPE
import android.location.Location
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.location.LocationManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberMarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.Alarm
import com.socrateslever.alarmeaqui.data.DangerPoint
import com.socrateslever.alarmeaqui.data.ItineraryStop
import com.socrateslever.alarmeaqui.data.AppTheme
import com.socrateslever.alarmeaqui.data.DistanceUnitSystem
import com.socrateslever.alarmeaqui.data.PaymentShortcut
import com.socrateslever.alarmeaqui.ui.components.ActionBanner
import com.socrateslever.alarmeaqui.ui.components.ActionBannerButton
import com.socrateslever.alarmeaqui.ui.theme.GeoAlarmTheme
import com.socrateslever.alarmeaqui.ui.theme.LocalAppTheme
import com.socrateslever.alarmeaqui.route.RoadRoute
import com.socrateslever.alarmeaqui.route.RoutePlanner
import com.socrateslever.alarmeaqui.utils.DistanceFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.delay

enum class ReliabilityBannerState {
    Hidden,
    BatteryOptimizationWarning,
    BatteryOptimizationSuccess,
    SamsungNowBarPrompt,
}

internal fun resolveReliabilityBannerState(
    batteryOptimizationState: ReliabilityBannerState,
    showSamsungNowBarPrompt: Boolean,
): ReliabilityBannerState = when {
    batteryOptimizationState != ReliabilityBannerState.Hidden -> batteryOptimizationState
    showSamsungNowBarPrompt -> ReliabilityBannerState.SamsungNowBarPrompt
    else -> ReliabilityBannerState.Hidden
}

internal fun reliabilityBannerStateForDisplay(
    currentState: ReliabilityBannerState,
    lastVisibleState: ReliabilityBannerState,
): ReliabilityBannerState {
    return if (currentState == ReliabilityBannerState.Hidden) {
        lastVisibleState
    } else {
        currentState
    }
}

@Composable
fun ActiveAlarmScreen(
    modifier: Modifier = Modifier,
    alarm: Alarm,
    progress: Int,
    distanceMeters: Int?,
    distanceUnitSystem: DistanceUnitSystem,
    currentLatitude: Double? = null,
    currentLongitude: Double? = null,
    speedMps: Float? = null,
    reliabilityBannerState: ReliabilityBannerState = ReliabilityBannerState.Hidden,
    onBatteryOptimizationClick: () -> Unit = {},
    onBatteryOptimizationSuccessShown: () -> Unit = {},
    onSamsungNowBarTroubleshootClick: () -> Unit = {},
    onSamsungNowBarLaterClick: () -> Unit = {},
    paymentShortcut: PaymentShortcut? = null,
    paymentShortcutAvailable: Boolean = false,
    onPaymentShortcutClick: () -> Unit = {},
    stops: List<ItineraryStop> = emptyList(),
    stopIndex: Int = 0,
    dangers: List<DangerPoint> = emptyList(),
    dangerAlertName: String? = null,
    dangerAlertDistanceMeters: Double? = null,
    onSkipStop: () -> Unit = {},
    onSilenceDanger: () -> Unit = {},
    onMarkDangerHere: () -> Unit = {},
    onStopAlarm: (Boolean) -> Unit,
) {
    val isItinerary = stops.isNotEmpty()
    val appTheme = LocalAppTheme.current
    val currentPositionEarly = if (currentLatitude != null && currentLongitude != null) {
        LatLng(currentLatitude, currentLongitude)
    } else {
        null
    }
    // If we know where the user is, distance is never "unknown": compute
    // it locally instead of waiting for the next service broadcast.
    val effectiveDistanceMeters = when {
        distanceMeters != null && distanceMeters >= 0 -> distanceMeters
        currentPositionEarly != null -> {
            val dest = Location("").apply {
                latitude = alarm.latitude
                longitude = alarm.longitude
            }
            val here = Location("").apply {
                latitude = currentPositionEarly.latitude
                longitude = currentPositionEarly.longitude
            }
            (here.distanceTo(dest) - alarm.radius).toInt().coerceAtLeast(0)
        }
        else -> null
    }
    val isArrived = effectiveDistanceMeters == 0
    val isFarState = false
    val isSearching = effectiveDistanceMeters == null
    val isLandscape = LocalConfiguration.current.orientation == ORIENTATION_LANDSCAPE
    var showCancelConfirm by remember { mutableStateOf(false) }
    val currentPosition = currentPositionEarly
    val screenContext = LocalContext.current
    var roadRoute by remember(alarm.id) { mutableStateOf<RoadRoute?>(null) }
    var routeTried by remember(alarm.id) { mutableStateOf(false) }
    // Rota pela estrada (OSRM, sem custo): busca uma vez e só recalcula
    // a cada 5 km andados ou desvio do traçado — nunca a cada fix.
    val positionBucket = currentPosition?.let {
        (it.latitude * 20).toInt() to (it.longitude * 20).toInt()
    }
    val remainingStopsKey = stops.drop(stopIndex).joinToString(",") { it.id }
    LaunchedEffect(positionBucket, alarm.id, remainingStopsKey) {
        val here = currentPosition ?: return@LaunchedEffect
        val route = withContext(Dispatchers.IO) {
            if (stops.isNotEmpty()) {
                RoutePlanner.routeForStops(
                    screenContext,
                    here,
                    stops.drop(stopIndex).map { LatLng(it.latitude, it.longitude) },
                )
            } else {
                RoutePlanner.routeFor(
                    screenContext, here, LatLng(alarm.latitude, alarm.longitude)
                )
            }
        }
        routeTried = true
        if (route != null) roadRoute = route
    }
    val routeTraveledMeters = roadRoute?.let { route ->
        currentPosition?.let { RoutePlanner.haversineMeters(route.origin, it) }
            ?: 0.0
    } ?: 0.0
    val routeRemainingMeters = roadRoute?.let { route ->
        if (stops.isNotEmpty()) {
            route.remainingToStopMeters(0, routeTraveledMeters)
                ?: (route.distanceMeters - routeTraveledMeters)
                    .coerceAtLeast(0.0)
        } else {
            (route.distanceMeters - routeTraveledMeters).coerceAtLeast(0.0)
        }
    }
    val finalRemainingMeters = roadRoute?.let { route ->
        (route.distanceMeters - routeTraveledMeters).coerceAtLeast(0.0)
    }
    val displayDistanceMeters = when {
        isArrived -> effectiveDistanceMeters
        routeRemainingMeters != null ->
            (routeRemainingMeters - alarm.radius).toInt().coerceAtLeast(0)
        else -> effectiveDistanceMeters
    }

    val targetProgress = when {
        isArrived -> 100f
        isFarState -> 4f
        isSearching -> 0f
        else -> progress.toFloat().coerceIn(0f, 100f)
    }
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "progress",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (appTheme == AppTheme.MAPA_TOTAL) {
            ActiveMap(
                alarm = alarm,
                currentPosition = currentPosition,
                roadRoute = roadRoute,
                modifier = Modifier.fillMaxSize(),
                fullMap = true,
                stops = stops.drop(stopIndex),
                dangers = dangers,
            )
        } else {
            SubtleTexture()
        }

        Column(modifier = Modifier.fillMaxSize()) {
            val lastVisibleReliabilityBannerState = remember {
                mutableStateOf(ReliabilityBannerState.Hidden)
            }
            LaunchedEffect(reliabilityBannerState) {
                if (reliabilityBannerState != ReliabilityBannerState.Hidden) {
                    lastVisibleReliabilityBannerState.value = reliabilityBannerState
                }
                if (reliabilityBannerState == ReliabilityBannerState.BatteryOptimizationSuccess) {
                    delay(900)
                    onBatteryOptimizationSuccessShown()
                }
            }
            AnimatedVisibility(
                visible = reliabilityBannerState != ReliabilityBannerState.Hidden,
                enter = fadeIn(animationSpec = tween(220)),
                exit = fadeOut(animationSpec = tween(350)),
            ) {
                ReliabilityBanner(
                    state = reliabilityBannerStateForDisplay(
                        currentState = reliabilityBannerState,
                        lastVisibleState = lastVisibleReliabilityBannerState.value,
                    ),
                    onBatteryOptimizationClick = onBatteryOptimizationClick,
                    onSamsungNowBarTroubleshootClick = onSamsungNowBarTroubleshootClick,
                    onSamsungNowBarLaterClick = onSamsungNowBarLaterClick,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
                )
            }

            if (dangerAlertName != null) {
                DangerBanner(
                    name = dangerAlertName,
                    distanceMeters = dangerAlertDistanceMeters,
                    distanceUnitSystem = distanceUnitSystem,
                    onSilence = onSilenceDanger,
                    modifier = Modifier.padding(
                        start = 20.dp, end = 20.dp, top = 12.dp,
                    ),
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        top = 12.dp,
                        bottom = if (isLandscape) 20.dp else 104.dp,
                    ),
                contentAlignment = if (appTheme == AppTheme.MAPA_TOTAL && !isLandscape) {
                    Alignment.BottomCenter
                } else {
                    Alignment.Center
                },
            ) {
                ActiveContent(
                    alarm = alarm,
                    distanceMeters = displayDistanceMeters,
                    roadRoute = roadRoute,
                    routeTried = routeTried,
                    distanceUnitSystem = distanceUnitSystem,
                    currentPosition = currentPosition,
                    speedMps = speedMps,
                    progress = animatedProgress,
                    isArrived = isArrived,
                    isFarState = isFarState,
                    isSearching = isSearching,
                    isLandscape = isLandscape,
                    fullMap = appTheme == AppTheme.MAPA_TOTAL,
                    paymentShortcut = paymentShortcut,
                    paymentShortcutAvailable = paymentShortcutAvailable,
                    onPaymentShortcutClick = onPaymentShortcutClick,
                    stops = stops,
                    stopIndex = stopIndex,
                    dangers = dangers,
                    finalRemainingMeters = finalRemainingMeters,
                    onSkipStop = onSkipStop,
                    onMarkDangerHere = onMarkDangerHere,
                    onCancelClick = { showCancelConfirm = true },
                    onTurnOffClick = { onStopAlarm(true) },
                )
            }
        }
    }

    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            title = {
                Text(
                    stringResource(
                        if (isItinerary) R.string.itinerary_cancel_confirm_title
                        else R.string.active_cancel_confirm_title
                    )
                )
            },
            text = {
                Text(
                    stringResource(
                        if (isItinerary) R.string.itinerary_cancel_confirm_text
                        else R.string.active_cancel_confirm_message
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCancelConfirm = false
                        onStopAlarm(false)
                    },
                ) {
                    Text(
                        text = stringResource(
                            if (isItinerary) R.string.itinerary_cancel
                            else R.string.cancel_alarm
                        ),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirm = false }) {
                    Text(stringResource(R.string.active_keep_monitoring))
                }
            },
        )
    }
}

@Composable
private fun ActiveContent(
    alarm: Alarm,
    distanceMeters: Int?,
    roadRoute: RoadRoute?,
    routeTried: Boolean,
    distanceUnitSystem: DistanceUnitSystem,
    currentPosition: LatLng?,
    speedMps: Float?,
    progress: Float,
    isArrived: Boolean,
    isFarState: Boolean,
    isSearching: Boolean,
    isLandscape: Boolean,
    fullMap: Boolean,
    paymentShortcut: PaymentShortcut?,
    paymentShortcutAvailable: Boolean,
    onPaymentShortcutClick: () -> Unit,
    stops: List<ItineraryStop> = emptyList(),
    stopIndex: Int = 0,
    dangers: List<DangerPoint> = emptyList(),
    finalRemainingMeters: Double? = null,
    onSkipStop: () -> Unit = {},
    onMarkDangerHere: () -> Unit = {},
    onCancelClick: () -> Unit,
    onTurnOffClick: () -> Unit,
) {
    val infoCard: @Composable (Modifier) -> Unit = { cardModifier ->
        InfoCard(
            alarm = alarm,
            distanceMeters = distanceMeters,
            roadRoute = roadRoute,
            routeTried = routeTried,
            distanceUnitSystem = distanceUnitSystem,
            speedMps = speedMps,
            progress = progress,
            isArrived = isArrived,
            isFarState = isFarState,
            isSearching = isSearching,
            paymentShortcut = paymentShortcut,
            paymentShortcutAvailable = paymentShortcutAvailable,
            onPaymentShortcutClick = onPaymentShortcutClick,
            stops = stops,
            stopIndex = stopIndex,
            finalRemainingMeters = finalRemainingMeters,
            onSkipStop = onSkipStop,
            onMarkDangerHere = onMarkDangerHere,
            onCancelClick = onCancelClick,
            onTurnOffClick = onTurnOffClick,
            modifier = cardModifier,
        )
    }

    when {
        fullMap && !isLandscape -> infoCard(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
        )
        isLandscape -> Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!fullMap) {
                MapCard(
                    alarm = alarm,
                    currentPosition = currentPosition,
                    roadRoute = roadRoute,
                    isSearching = isSearching,
                    stops = stops.drop(stopIndex),
                    dangers = dangers,
                    modifier = Modifier
                        .weight(1.2f)
                        .heightIn(min = 240.dp, max = 420.dp),
                )
            } else {
                Spacer(Modifier.weight(1.2f))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                infoCard(Modifier.fillMaxWidth())
            }
        }
        else -> Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MapCard(
                alarm = alarm,
                currentPosition = currentPosition,
                roadRoute = roadRoute,
                isSearching = isSearching,
                stops = stops.drop(stopIndex),
                dangers = dangers,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(224.dp),
            )
            infoCard(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun MapCard(
    alarm: Alarm,
    currentPosition: LatLng?,
    roadRoute: RoadRoute?,
    isSearching: Boolean,
    modifier: Modifier = Modifier,
    stops: List<ItineraryStop> = emptyList(),
    dangers: List<DangerPoint> = emptyList(),
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 4.dp,
        modifier = modifier,
    ) {
        Box(modifier = Modifier.clip(RoundedCornerShape(24.dp))) {
            ActiveMap(
                alarm = alarm,
                currentPosition = currentPosition,
                roadRoute = roadRoute,
                modifier = Modifier.fillMaxSize(),
                stops = stops,
                dangers = dangers,
            )
            if (isSearching) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        PulsingLocationIcon(size = 20.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.active_searching_gps),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

/** Real Google map: destination, radius circle, your position and the straight path. */
@Composable
private fun ActiveMap(
    alarm: Alarm,
    currentPosition: LatLng?,
    roadRoute: RoadRoute?,
    modifier: Modifier = Modifier,
    fullMap: Boolean = false,
    stops: List<ItineraryStop> = emptyList(),
    dangers: List<DangerPoint> = emptyList(),
) {
    val context = LocalContext.current
    val appTheme = LocalAppTheme.current
    val destination = remember(alarm.id) { LatLng(alarm.latitude, alarm.longitude) }
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(destination, 12f)
    }
    var fittedForAlarm by remember(alarm.id) { mutableStateOf(false) }
    var recenterTick by remember { mutableStateOf(0) }

    fun frameCamera() {
        val here = currentPosition ?: return
        val results = FloatArray(1)
        Location.distanceBetween(
            here.latitude, here.longitude,
            destination.latitude, destination.longitude, results,
        )
        val distance = results[0]
        runCatching {
            if (distance > 30_000f) {
                // Far trip (e.g. Manaus -> Itacoatiara): framing both ends
                // shrinks the map to nothing. Stay on the user at city
                // zoom; the line and marker still point to the destination.
                cameraPositionState.move(
                    CameraUpdateFactory.newLatLngZoom(here, 12f),
                )
            } else {
                val bounds = LatLngBounds.builder()
                    .include(here)
                    .include(destination)
                    .build()
                cameraPositionState.move(
                    CameraUpdateFactory.newLatLngBounds(bounds, 110),
                )
            }
        }
    }

    LaunchedEffect(currentPosition, destination) {
        if (currentPosition != null && !fittedForAlarm) {
            fittedForAlarm = true
            frameCamera()
        }
    }
    LaunchedEffect(recenterTick) {
        if (recenterTick > 0) frameCamera()
    }
    // Mapa preto: trocar o estilo JSON com o mapa já criado faz o
    // Maps Compose renderizar preto, e estilo customizado em tema claro
    // apagava as ruas. Só o Noite usa estilo (escuro, ruas claras);
    // Amanhecer e Mapa total usam o estilo padrão do Google, legível.
    // O key(appTheme) recria o mapa ao trocar de tema, sem resíduo.
    val appDark = com.socrateslever.alarmeaqui.ui.theme.LocalAppDark.current
    val properties = remember(appTheme, appDark) {
        MapProperties(
            isMyLocationEnabled = false,
            mapStyleOptions = if (appDark) {
                MapStyleOptions.loadRawResourceStyle(context, R.raw.map_style_dark)
            } else {
                null
            },
        )
    }
    var mapLoaded by remember(appTheme, appDark) { mutableStateOf(false) }
    Box(modifier = modifier) {
      key(appTheme, appDark) {
        GoogleMap(
            onMapLoaded = { mapLoaded = true },
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraPositionState,
            properties = properties,
            uiSettings = MapUiSettings(
                zoomControlsEnabled = false,
                myLocationButtonEnabled = false,
                scrollGesturesEnabled = true,
                zoomGesturesEnabled = true,
                tiltGesturesEnabled = false,
                rotationGesturesEnabled = false,
            ),
        ) {
            if (roadRoute != null && roadRoute.points.size >= 2) {
                // Rota de verdade, pela estrada.
                Polyline(
                    points = roadRoute.points,
                    color = Color(0xFF0E7C72),
                    width = 9f,
                )
            } else if (currentPosition != null) {
                // Sem rota (sem internet/erro): linha reta tracejada,
                // identificada pelo selo "linha reta" no cartão.
                Polyline(
                    points = listOf(currentPosition, destination),
                    color = Color(0xFF0E7C72).copy(alpha = 0.75f),
                    width = 6f,
                    pattern = listOf(Dash(24f), Gap(16f)),
                )
            }
            if (currentPosition != null) {
                // Halo + car badge, fully opaque and on top of every
                // other map element: your position is the one thing
                // that can never look dimmed ("ofuscado") on screen.
                Circle(
                    center = currentPosition,
                    radius = 70.0,
                    fillColor = Color(0xFF1A73E8).copy(alpha = 0.22f),
                    strokeColor = Color(0xFF1A73E8),
                    strokeWidth = 4f,
                    zIndex = 8f,
                )
                key(currentPosition.latitude, currentPosition.longitude) {
                    Marker(
                        state = rememberMarkerState(position = currentPosition),
                        title = stringResource(R.string.active_you),
                        icon = carMarkerIcon(),
                        anchor = Offset(0.5f, 0.5f),
                        alpha = 1f,
                        zIndex = 10f,
                    )
                }
            }
            key(destination.latitude, destination.longitude) {
                Marker(
                    state = rememberMarkerState(position = destination),
                    title = alarm.name,
                    icon = BitmapDescriptorFactory.defaultMarker(
                        BitmapDescriptorFactory.HUE_RED,
                    ),
                    alpha = 1f,
                    zIndex = 6f,
                )
            }
            Circle(
                center = destination,
                radius = alarm.radius,
                fillColor = Color(0xFF0E7C72).copy(alpha = 0.14f),
                strokeColor = Color(0xFF0E7C72).copy(alpha = 0.85f),
                strokeWidth = 3f,
            )
            // Próximas paradas do roteiro
            stops.drop(1).forEach { stop ->
                val pos = LatLng(stop.latitude, stop.longitude)
                key(stop.id, pos.latitude, pos.longitude) {
                    Marker(
                        state = rememberMarkerState(position = pos),
                        title = stop.name,
                        icon = BitmapDescriptorFactory.defaultMarker(
                            BitmapDescriptorFactory.HUE_ORANGE,
                        ),
                        alpha = 1f,
                        zIndex = 5f,
                    )
                }
                Circle(
                    center = pos,
                    radius = stop.radiusMeters,
                    fillColor = Color(0xFFB97A1E).copy(alpha = 0.12f),
                    strokeColor = Color(0xFFB97A1E).copy(alpha = 0.85f),
                    strokeWidth = 3f,
                )
            }
            // Perigos ativos no caminho
            dangers.filter { it.isActive }.forEach { danger ->
                val pos = LatLng(danger.latitude, danger.longitude)
                key(danger.id, pos.latitude, pos.longitude) {
                    Marker(
                        state = rememberMarkerState(position = pos),
                        title = danger.name,
                        icon = BitmapDescriptorFactory.defaultMarker(
                            BitmapDescriptorFactory.HUE_YELLOW,
                        ),
                        alpha = 1f,
                        zIndex = 5f,
                    )
                }
                Circle(
                    center = pos,
                    radius = danger.radiusMeters,
                    fillColor = Color(0xFFBA2B1E).copy(alpha = 0.14f),
                    strokeColor = Color(0xFFBA2B1E).copy(alpha = 0.85f),
                    strokeWidth = 3f,
                )
            }
        }
      }
        if (!mapLoaded) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp),
            ) {
                Text(
                    text = stringResource(R.string.active_map_loading),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
        if (currentPosition != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = 12.dp,
                        bottom = if (fullMap) 150.dp else 12.dp,
                    ),
            ) {
                IconButton(onClick = { recenterTick++ }) {
                    Icon(
                        imageVector = Icons.Default.MyLocation,
                        contentDescription = stringResource(R.string.active_recenter),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

/**
 * Never leave "searching GPS" without an exit: if permission is missing
 * or device location is off, say so with a button; if it just takes
 * long, offer the same doors after a short wait.
 */
@Composable
private fun SearchingGpsHelp() {
    val context = LocalContext.current
    val hasPermission = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    val locationManager = context.getSystemService(LocationManager::class.java)
    val locationOn = locationManager?.isLocationEnabled == true
    var waitedLong by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(15_000)
        waitedLong = true
    }
    if (hasPermission && locationOn && !waitedLong) return

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.LocationOff,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(
                        when {
                            !hasPermission -> R.string.active_gps_no_permission
                            !locationOn -> R.string.active_gps_off
                            else -> R.string.active_gps_slow
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!locationOn) {
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS),
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.active_gps_turn_on))
                    }
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + context.packageName),
                                ),
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.active_gps_open_settings))
                }
            }
        }
    }
}

@Composable
private fun InfoCard(
    alarm: Alarm,
    distanceMeters: Int?,
    roadRoute: RoadRoute?,
    routeTried: Boolean,
    distanceUnitSystem: DistanceUnitSystem,
    speedMps: Float?,
    progress: Float,
    isArrived: Boolean,
    isFarState: Boolean,
    isSearching: Boolean,
    paymentShortcut: PaymentShortcut?,
    paymentShortcutAvailable: Boolean,
    onPaymentShortcutClick: () -> Unit,
    stops: List<ItineraryStop> = emptyList(),
    stopIndex: Int = 0,
    finalRemainingMeters: Double? = null,
    onSkipStop: () -> Unit = {},
    onMarkDangerHere: () -> Unit = {},
    onCancelClick: () -> Unit,
    onTurnOffClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val isItinerary = stops.isNotEmpty()
    var showSkipConfirm by remember { mutableStateOf(false) }
    val distanceText = distanceMeters?.takeIf { it > 0 }?.let {
        DistanceFormatter.format(context, it.toDouble(), distanceUnitSystem, locale)
    }
    val radiusText = DistanceFormatter.format(context, alarm.radius, distanceUnitSystem, locale)
    var expanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        shadowElevation = 6.dp,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(
                    progress = progress,
                    isSearching = isSearching,
                    modifier = Modifier.size(58.dp),
                ) {
                    when {
                        isArrived -> Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp),
                        )
                        isSearching -> PulsingLocationIcon(size = 24.dp)
                        else -> Text(
                            text = "${progress.toInt()}%",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isArrived -> stringResource(R.string.arrived_status)
                            isSearching -> stringResource(R.string.active_searching_gps)
                            else -> distanceText.orEmpty()
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (isSearching || isArrived) {
                            alarm.name
                        } else {
                            stringResource(R.string.active_until_destination, alarm.name)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusChip()
            }

            Spacer(Modifier.height(8.dp))
            if (isSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                SearchingGpsHelp()
            } else {
                LinearProgressIndicator(
                    progress = { (progress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                // Detalhes secundários numa linha compacta; tocar expande.
                val eta = etaText(distanceMeters, speedMps, roadRoute)
                val details = buildList {
                    if (eta != null) {
                        add(stringResource(R.string.active_info_eta_short, eta))
                    }
                    if (speedMps != null && speedMps > 1f) {
                        add(
                            stringResource(
                                R.string.active_speed_value,
                                (speedMps * 3.6f).toInt(),
                            )
                        )
                    }
                    add(stringResource(R.string.active_info_radius_short, radiusText))
                    add(
                        stringResource(
                            if (roadRoute != null) {
                                R.string.active_route_road
                            } else {
                                R.string.active_route_straight
                            }
                        )
                    )
                }
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = details.joinToString("  ·  "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (expanded) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (expanded) {
                    Text(
                        text = stringResource(
                            R.string.active_progress_value,
                            progress.toInt(),
                        ) + if (routeTried && roadRoute == null) {
                            " · " + stringResource(R.string.active_route_straight_hint)
                        } else {
                            ""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                }
            }

            if (isItinerary && !isArrived) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(
                        R.string.itinerary_active_stop,
                        stopIndex + 1,
                        stops.size,
                    ) + stops.drop(stopIndex + 1)
                        .takeIf { it.isNotEmpty() }
                        ?.let { upcoming ->
                            " · " + stringResource(
                                R.string.itinerary_upcoming,
                                upcoming.joinToString(", ") { it.name },
                            )
                        }.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val finalStop = stops.lastOrNull()
                if (finalStop != null && stopIndex < stops.lastIndex) {
                    val finalEta = etaText(
                        finalRemainingMeters?.toInt(),
                        speedMps,
                        roadRoute,
                    )
                    Text(
                        text = if (finalEta != null) {
                            stringResource(
                                R.string.itinerary_final_eta,
                                finalStop.name,
                                finalEta,
                            )
                        } else if (finalRemainingMeters != null) {
                            stringResource(
                                R.string.itinerary_final_distance,
                                DistanceFormatter.format(
                                    context,
                                    finalRemainingMeters,
                                    distanceUnitSystem,
                                    locale,
                                ),
                            )
                        } else {
                            finalStop.name
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (stopIndex < stops.lastIndex) {
                        OutlinedButton(
                            onClick = { showSkipConfirm = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.Filled.SkipNext,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(R.string.itinerary_skip_stop),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onMarkDangerHere,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Filled.WarningAmber,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.danger_mark_here),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            if (isArrived) {
                Button(
                    onClick = onTurnOffClick,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .widthIn(min = 180.dp, max = 260.dp)
                        .height(48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.notification_turn_off),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                OutlinedButton(
                    onClick = onCancelClick,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .widthIn(min = 180.dp, max = 260.dp)
                        .height(44.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (isItinerary) R.string.itinerary_cancel
                            else R.string.cancel_alarm
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (!isItinerary && !isArrived) {
                TextButton(
                    onClick = onMarkDangerHere,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Icon(
                        Icons.Filled.WarningAmber,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.danger_mark_here))
                }
            }
            if (paymentShortcutAvailable) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    PaymentShortcutPrompt(
                        paymentShortcut = paymentShortcut,
                        onClick = onPaymentShortcutClick,
                    )
                }
            }
        }
    }
    if (showSkipConfirm) {
        AlertDialog(
            onDismissRequest = { showSkipConfirm = false },
            title = { Text(stringResource(R.string.itinerary_skip_confirm_title)) },
            text = { Text(stringResource(R.string.itinerary_skip_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    showSkipConfirm = false
                    onSkipStop()
                }) {
                    Text(stringResource(R.string.itinerary_skip_stop))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSkipConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

/** Aviso de perigo na tela ativa: nome, distância e silenciar. */
@Composable
private fun DangerBanner(
    name: String,
    distanceMeters: Double?,
    distanceUnitSystem: DistanceUnitSystem,
    onSilence: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shadowElevation = 4.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.danger_ahead_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (distanceMeters != null) {
                        stringResource(
                            R.string.danger_ahead_text,
                            name,
                            DistanceFormatter.format(
                                context, distanceMeters, distanceUnitSystem, locale,
                            ),
                        )
                    } else {
                        name
                    },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onSilence) {
                Text(
                    stringResource(R.string.danger_silence_short),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * ETA pela rota quando ela existe (duração do OSRM proporcional ao que
 * falta); senão, pela velocidade atual. Null parado ou sem distância.
 */
@Composable
private fun etaText(
    distanceMeters: Int?,
    speedMps: Float?,
    roadRoute: RoadRoute?,
): String? {
    if (distanceMeters == null || distanceMeters <= 0) return null
    val locale = LocalConfiguration.current.locales[0]
    val totalMinutes = when {
        roadRoute != null && roadRoute.durationSeconds > 0 &&
            roadRoute.distanceMeters > 0 -> {
            val fraction = (distanceMeters / roadRoute.distanceMeters)
                .coerceIn(0.0, 1.0)
            (roadRoute.durationSeconds * fraction / 60.0).toInt()
        }
        speedMps != null && speedMps >= 1.5f ->
            (distanceMeters / speedMps / 60f).toInt()
        else -> return null
    }.coerceAtLeast(1)
    val arrival = SimpleDateFormat("HH:mm", locale)
        .format(Date(System.currentTimeMillis() + totalMinutes * 60_000L))
    val inText = if (totalMinutes < 60) {
        stringResource(R.string.active_eta_in_minutes, totalMinutes)
    } else {
        stringResource(R.string.active_eta_in_hours, totalMinutes / 60, totalMinutes % 60)
    }
    return "$arrival · $inText"
}

@Composable
private fun StatusChip() {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.active_monitoring_short),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PulsingLocationIcon(size: androidx.compose.ui.unit.Dp) {
    val transition = rememberInfiniteTransition(label = "gps-pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "gps-alpha",
    )
    Icon(
        imageVector = Icons.Default.MyLocation,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary.copy(alpha = alpha),
        modifier = Modifier.size(size),
    )
}

@Composable
private fun ProgressRing(
    progress: Float,
    isSearching: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val arcColor = MaterialTheme.colorScheme.primary
    val transition = rememberInfiniteTransition(label = "ring-spin")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing),
        ),
        label = "ring-angle",
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2f + 2.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            when {
                isSearching -> drawArc(
                    color = arcColor,
                    startAngle = -90f + spin,
                    sweepAngle = 80f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                progress > 0f -> drawArc(
                    color = arcColor,
                    startAngle = -90f,
                    sweepAngle = 360f * (progress / 100f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

/** Calm dotted texture behind the cards; nothing clipped at the edges. */
@Composable
private fun SubtleTexture() {
    val dotColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.05f)
    Canvas(modifier = Modifier.fillMaxSize()) {
        val step = 34.dp.toPx()
        val dotRadius = 1.6.dp.toPx()
        var y = step
        while (y < size.height) {
            var x = step
            while (x < size.width) {
                drawCircle(color = dotColor, radius = dotRadius, center = Offset(x, y))
                x += step
            }
            y += step
        }
    }
}

@Composable
private fun ReliabilityBanner(
    state: ReliabilityBannerState,
    onBatteryOptimizationClick: () -> Unit,
    onSamsungNowBarTroubleshootClick: () -> Unit,
    onSamsungNowBarLaterClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val darkTheme = com.socrateslever.alarmeaqui.ui.theme.LocalAppDark.current
    val targetContainerColor = when (state) {
        ReliabilityBannerState.BatteryOptimizationWarning -> MaterialTheme.colorScheme.errorContainer
        ReliabilityBannerState.SamsungNowBarPrompt -> MaterialTheme.colorScheme.secondaryContainer
        ReliabilityBannerState.BatteryOptimizationSuccess ->
            if (darkTheme) Color(0xFF1B5E20) else Color(0xFFC8E6C9)
        ReliabilityBannerState.Hidden -> MaterialTheme.colorScheme.surfaceContainer
    }
    val targetContentColor = when (state) {
        ReliabilityBannerState.BatteryOptimizationWarning -> MaterialTheme.colorScheme.onErrorContainer
        ReliabilityBannerState.SamsungNowBarPrompt -> MaterialTheme.colorScheme.onSecondaryContainer
        ReliabilityBannerState.BatteryOptimizationSuccess ->
            if (darkTheme) Color(0xFFC8E6C9) else Color(0xFF0B3D16)
        ReliabilityBannerState.Hidden -> MaterialTheme.colorScheme.onSurface
    }
    ActionBanner(
        icon = when (state) {
            ReliabilityBannerState.BatteryOptimizationWarning -> Icons.Default.BatteryAlert
            ReliabilityBannerState.SamsungNowBarPrompt -> Icons.Outlined.Info
            else -> Icons.Default.CheckCircle
        },
        message = stringResource(
            when (state) {
                ReliabilityBannerState.BatteryOptimizationWarning ->
                    R.string.battery_optimization_banner_message
                ReliabilityBannerState.SamsungNowBarPrompt ->
                    R.string.samsung_now_bar_banner_message
                ReliabilityBannerState.BatteryOptimizationSuccess ->
                    R.string.battery_optimization_success_message
                ReliabilityBannerState.Hidden ->
                    R.string.battery_optimization_success_message
            }
        ),
        containerColor = targetContainerColor,
        contentColor = targetContentColor,
        modifier = modifier,
        showActions = state == ReliabilityBannerState.BatteryOptimizationWarning ||
            state == ReliabilityBannerState.SamsungNowBarPrompt,
    ) {
        if (state == ReliabilityBannerState.SamsungNowBarPrompt) {
            ActionBannerButton(
                text = stringResource(R.string.samsung_now_bar_later),
                onClick = onSamsungNowBarLaterClick,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            )
        }
        if (state == ReliabilityBannerState.BatteryOptimizationWarning ||
            state == ReliabilityBannerState.SamsungNowBarPrompt
        ) {
            ActionBannerButton(
                text = stringResource(
                    if (state == ReliabilityBannerState.BatteryOptimizationWarning) {
                        R.string.battery_optimization_allow_now
                    } else {
                        R.string.samsung_now_bar_troubleshoot
                    }
                ),
                onClick = if (state == ReliabilityBannerState.BatteryOptimizationWarning) {
                    onBatteryOptimizationClick
                } else {
                    onSamsungNowBarTroubleshootClick
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            )
        }
    }
}

@Composable
private fun PaymentShortcutPrompt(
    paymentShortcut: PaymentShortcut?,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick) {
        Icon(
            imageVector = if (paymentShortcut == null) {
                Icons.AutoMirrored.Filled.ArrowForward
            } else {
                Icons.Outlined.Info
            },
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = if (paymentShortcut == null) {
                stringResource(R.string.payment_shortcut_active_prompt_off)
            } else {
                stringResource(
                    R.string.payment_shortcut_active_prompt_on,
                    paymentShortcut.displayName,
                )
            },
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

private val previewAlarm = Alarm(
    name = "Itacoatiara",
    latitude = -3.1431,
    longitude = -58.4444,
    radius = 5000.0,
    isEnabled = true,
)

@Preview(name = "Ativo · Noite · 42 km", widthDp = 360, heightDp = 740)
@Composable
private fun ActiveNoitePreview() {
    GeoAlarmTheme(appTheme = AppTheme.NOITE) {
        ActiveAlarmScreen(
            alarm = previewAlarm,
            progress = 62,
            distanceMeters = 42000,
            distanceUnitSystem = DistanceUnitSystem.METRIC,
            currentLatitude = -3.1190,
            currentLongitude = -60.0217,
            speedMps = 17f,
            onStopAlarm = {},
        )
    }
}

@Preview(name = "Ativo · Amanhecer · buscando GPS", widthDp = 360, heightDp = 740)
@Composable
private fun ActiveSearchingPreview() {
    GeoAlarmTheme(appTheme = AppTheme.AMANHECER) {
        ActiveAlarmScreen(
            alarm = previewAlarm,
            progress = 0,
            distanceMeters = null,
            distanceUnitSystem = DistanceUnitSystem.METRIC,
            onStopAlarm = {},
        )
    }
}

private var cachedCarMarkerIcon: BitmapDescriptor? = null

/**
 * Your car on the map: opaque blue badge with a white border and a
 * white car silhouette, drawn large enough to read at a glance in
 * every theme. Cached; the bitmap never changes.
 */
private fun carMarkerIcon(): BitmapDescriptor {
    cachedCarMarkerIcon?.let { return it }
    val size = 144
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val center = size / 2f
    // White border ring, then the blue disc.
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(center, center, center - 2f, paint)
    paint.color = android.graphics.Color.rgb(0x1A, 0x73, 0xE8)
    canvas.drawCircle(center, center, center - 12f, paint)
    // Car silhouette (top view): body, cabin and wheels in white/blue.
    paint.color = android.graphics.Color.WHITE
    val body = AndroidPath().apply {
        moveTo(center - 26f, center + 34f)
        lineTo(center - 26f, center - 6f)
        quadTo(center - 26f, center - 16f, center - 16f, center - 20f)
        lineTo(center - 12f, center - 38f)
        quadTo(center - 10f, center - 46f, center, center - 46f)
        quadTo(center + 10f, center - 46f, center + 12f, center - 38f)
        lineTo(center + 16f, center - 20f)
        quadTo(center + 26f, center - 16f, center + 26f, center - 6f)
        lineTo(center + 26f, center + 34f)
        quadTo(center + 26f, center + 42f, center + 18f, center + 42f)
        lineTo(center - 18f, center + 42f)
        quadTo(center - 26f, center + 42f, center - 26f, center + 34f)
        close()
    }
    canvas.drawPath(body, paint)
    // Windshield and rear window cut back to blue.
    paint.color = android.graphics.Color.rgb(0x1A, 0x73, 0xE8)
    canvas.drawRoundRect(
        center - 15f, center - 34f, center + 15f, center - 16f, 6f, 6f, paint,
    )
    canvas.drawRoundRect(
        center - 15f, center + 18f, center + 15f, center + 32f, 6f, 6f, paint,
    )
    val descriptor = BitmapDescriptorFactory.fromBitmap(bitmap)
    cachedCarMarkerIcon = descriptor
    return descriptor
}
