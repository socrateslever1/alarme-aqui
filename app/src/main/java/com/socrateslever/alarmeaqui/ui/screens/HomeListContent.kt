package com.socrateslever.alarmeaqui.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberMarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.Alarm
import com.socrateslever.alarmeaqui.data.AlarmSchedule
import com.socrateslever.alarmeaqui.data.DangerPoint
import com.socrateslever.alarmeaqui.data.AppTheme
import com.socrateslever.alarmeaqui.data.DistanceUnitSystem
import com.socrateslever.alarmeaqui.data.ScheduleWithAlarm
import com.socrateslever.alarmeaqui.ui.components.AlarmList
import com.socrateslever.alarmeaqui.ui.theme.GeoAlarmTheme
import com.socrateslever.alarmeaqui.ui.theme.LocalAppTheme
import com.socrateslever.alarmeaqui.ui.viewmodel.HomeListUiState
import com.socrateslever.alarmeaqui.utils.DistanceFormatter

private enum class HomeListContentState {
    Loading,
    Empty,
    Content,
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HomeListContent(
    state: HomeListUiState,
    contentPadding: PaddingValues,
    loadingTopPadding: PaddingValues,
    onAlarmClick: (Alarm) -> Unit,
    onToggleAlarm: (Alarm, Boolean) -> Unit,
    onScheduleClick: (ScheduleWithAlarm) -> Unit,
    onToggleSchedule: (AlarmSchedule, Boolean) -> Unit,
    onAddAlarm: () -> Unit,
    onAddSchedule: () -> Unit,
    onOpenWidgetPicker: () -> Unit,
    distanceUnitSystem: DistanceUnitSystem = DistanceUnitSystem.METRIC,
    highlightedAlarmId: String?,
    highlightedScheduleId: String?,
    onHighlightFinished: () -> Unit,
    modifier: Modifier = Modifier,
    dangers: List<DangerPoint> = emptyList(),
    onOpenItineraries: () -> Unit = {},
    onOpenDangers: () -> Unit = {},
) {
    val isFullMap = LocalAppTheme.current == AppTheme.MAPA_TOTAL
    val targetState = when {
        state.isLoading -> HomeListContentState.Loading
        state.alarms.isEmpty() && state.schedules.isEmpty() -> HomeListContentState.Empty
        else -> HomeListContentState.Content
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (isFullMap) {
            FullMapBackground(alarms = state.alarms, dangers = dangers)
        }
        AnimatedContent(
            targetState = targetState,
            transitionSpec = {
                (fadeIn() + slideInVertically { it / 12 })
                    .togetherWith(fadeOut() + slideOutVertically { -it / 12 })
            },
            label = "HomeListContentTransition",
        ) { contentState ->
            when (contentState) {
                HomeListContentState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(loadingTopPadding),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        LoadingIndicator(modifier = Modifier.size(64.dp))
                    }
                }

                HomeListContentState.Empty -> {
                    if (isFullMap) {
                        FullMapHome(
                            state = state,
                            contentPadding = contentPadding,
                            distanceUnitSystem = distanceUnitSystem,
                            onAlarmClick = onAlarmClick,
                            onToggleAlarm = onToggleAlarm,
                            onScheduleClick = onScheduleClick,
                            onToggleSchedule = onToggleSchedule,
                            onAddAlarm = onAddAlarm,
                            onAddSchedule = onAddSchedule,
                            onOpenWidgetPicker = onOpenWidgetPicker,
                            highlightedAlarmId = highlightedAlarmId,
                            highlightedScheduleId = highlightedScheduleId,
                            onHighlightFinished = onHighlightFinished,
                            onOpenItineraries = onOpenItineraries,
                            onOpenDangers = onOpenDangers,
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.home_hero_title),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = stringResource(R.string.home_hero_empty),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 12.dp, bottom = 28.dp),
                            )
                            Button(
                                onClick = onAddAlarm,
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                )
                                Text(
                                    text = stringResource(R.string.add_alarm),
                                    modifier = Modifier.padding(start = 8.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            Box(modifier = Modifier.padding(top = 20.dp)) {
                                TripHomeSection(
                                    onOpenItineraries = onOpenItineraries,
                                    onOpenDangers = onOpenDangers,
                                )
                            }
                        }
                    }
                }

                HomeListContentState.Content -> {
                    if (isFullMap) {
                        FullMapHome(
                            state = state,
                            contentPadding = contentPadding,
                            distanceUnitSystem = distanceUnitSystem,
                            onAlarmClick = onAlarmClick,
                            onToggleAlarm = onToggleAlarm,
                            onScheduleClick = onScheduleClick,
                            onToggleSchedule = onToggleSchedule,
                            onAddAlarm = onAddAlarm,
                            onAddSchedule = onAddSchedule,
                            onOpenWidgetPicker = onOpenWidgetPicker,
                            highlightedAlarmId = highlightedAlarmId,
                            highlightedScheduleId = highlightedScheduleId,
                            onHighlightFinished = onHighlightFinished,
                            onOpenItineraries = onOpenItineraries,
                            onOpenDangers = onOpenDangers,
                        )
                    } else {
                        AlarmList(
                            alarms = state.alarms,
                            schedules = state.schedules,
                            contentPadding = contentPadding,
                            onAlarmClick = onAlarmClick,
                            onToggleAlarm = onToggleAlarm,
                            onScheduleClick = onScheduleClick,
                            onToggleSchedule = onToggleSchedule,
                            onAddAlarm = onAddAlarm,
                            onAddSchedule = onAddSchedule,
                            onOpenWidgetPicker = onOpenWidgetPicker,
                            distanceUnitSystem = distanceUnitSystem,
                            highlightedAlarmId = highlightedAlarmId,
                            highlightedScheduleId = highlightedScheduleId,
                            onHighlightFinished = onHighlightFinished,
                            tripSection = {
                                TripHomeSection(
                                    onOpenItineraries = onOpenItineraries,
                                    onOpenDangers = onOpenDangers,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Mapa total: map fills the screen and stays free in the middle.
 * Only a compact strip on top and a compact sheet at the bottom;
 * the full alarm/schedule list lives in a sheet that rises on tap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullMapHome(
    state: HomeListUiState,
    contentPadding: PaddingValues,
    distanceUnitSystem: DistanceUnitSystem,
    onAlarmClick: (Alarm) -> Unit,
    onToggleAlarm: (Alarm, Boolean) -> Unit,
    onScheduleClick: (ScheduleWithAlarm) -> Unit,
    onToggleSchedule: (AlarmSchedule, Boolean) -> Unit,
    onAddAlarm: () -> Unit,
    onAddSchedule: () -> Unit,
    onOpenWidgetPicker: () -> Unit,
    highlightedAlarmId: String?,
    highlightedScheduleId: String?,
    onHighlightFinished: () -> Unit,
    onOpenItineraries: () -> Unit = {},
    onOpenDangers: () -> Unit = {},
) {
    val context = LocalContext.current
    val nextAlarm = state.alarms.firstOrNull { it.isEnabled } ?: state.alarms.firstOrNull()
    var showAll by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        // Compact top strip
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = contentPadding.calculateTopPadding(),
                ),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_hero_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (nextAlarm != null) {
                        nextAlarm.name + " · " + stringResource(
                                R.string.home_hero_radius,
                                DistanceFormatter.format(
                                    context,
                                    nextAlarm.radius,
                                    distanceUnitSystem,
                                ),
                            )
                    } else {
                        stringResource(R.string.home_hero_empty)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Compact bottom sheet: next alarm + compressed actions
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            ),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    bottom = contentPadding.calculateBottomPadding(),
                ),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (nextAlarm != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = nextAlarm.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { onToggleAlarm(nextAlarm, true) },
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                        ) {
                            Text(stringResource(R.string.button_start))
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = onAddAlarm,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1.2f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.new_alarm),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    FilledTonalButton(
                        onClick = onAddSchedule,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1.3f),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CalendarMonth,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.section_schedules),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    FilledTonalButton(
                        onClick = { showAll = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(0.8f),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.List,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.home_see_all),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = onOpenItineraries,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Route,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.itineraries_title),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    FilledTonalButton(
                        onClick = onOpenDangers,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.dangers_title),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
        }
    }

    if (showAll) {
        ModalBottomSheet(
            onDismissRequest = { showAll = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        ) {
            Box(modifier = Modifier.fillMaxHeight(0.85f)) {
                AlarmList(
                    alarms = state.alarms,
                    schedules = state.schedules,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 32.dp,
                    ),
                    onAlarmClick = { alarm ->
                        showAll = false
                        onAlarmClick(alarm)
                    },
                    onToggleAlarm = onToggleAlarm,
                    onScheduleClick = { schedule ->
                        showAll = false
                        onScheduleClick(schedule)
                    },
                    onToggleSchedule = onToggleSchedule,
                    onAddAlarm = {
                        showAll = false
                        onAddAlarm()
                    },
                    onAddSchedule = {
                        showAll = false
                        onAddSchedule()
                    },
                    onOpenWidgetPicker = onOpenWidgetPicker,
                    distanceUnitSystem = distanceUnitSystem,
                    highlightedAlarmId = highlightedAlarmId,
                    highlightedScheduleId = highlightedScheduleId,
                    onHighlightFinished = onHighlightFinished,
                    showHero = false,
                )
            }
        }
    }
}

@Preview(name = "Home list empty", widthDp = 360, heightDp = 720)
@Composable
private fun HomeListContentEmptyPreview() {
    GeoAlarmTheme {
        Surface {
            HomeListContent(
                state = HomeListUiState(isLoading = false),
                contentPadding = PaddingValues(16.dp),
                loadingTopPadding = PaddingValues(top = 24.dp),
                onAlarmClick = {},
                onToggleAlarm = { _, _ -> },
                onScheduleClick = {},
                onToggleSchedule = { _, _ -> },
                onAddAlarm = {},
                onAddSchedule = {},
                onOpenWidgetPicker = {},
                highlightedAlarmId = null,
                highlightedScheduleId = null,
                onHighlightFinished = {},
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun FullMapBackground(alarms: List<Alarm>, dangers: List<DangerPoint> = emptyList()) {
    val context = LocalContext.current
    val first = alarms.firstOrNull { it.isEnabled } ?: alarms.firstOrNull()
    val center = remember(first?.id) {
        if (first != null) LatLng(first.latitude, first.longitude)
        else LatLng(-3.1190275, -60.0217314) // Manaus
    }
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(center, 13f)
    }
    val hasLocationPermission = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    val appDark = com.socrateslever.alarmeaqui.ui.theme.LocalAppDark.current
    androidx.compose.runtime.key(appDark) {
    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = cameraPositionState,
        properties = MapProperties(
            isMyLocationEnabled = hasLocationPermission,
            // De dia, estilo padrão do Google (legível). De noite, estilo
            // escuro para o mapa não estourar branco; key(appDark) recria
            // o mapa na virada, sem resíduo do estilo anterior.
            mapStyleOptions = if (appDark) {
                com.google.android.gms.maps.model.MapStyleOptions
                    .loadRawResourceStyle(context, com.socrateslever.alarmeaqui.R.raw.map_style_dark)
            } else {
                null
            },
        ),
        uiSettings = MapUiSettings(
            zoomControlsEnabled = false,
            myLocationButtonEnabled = false,
            scrollGesturesEnabled = true,
            zoomGesturesEnabled = true,
            tiltGesturesEnabled = false,
            rotationGesturesEnabled = false,
        ),
    ) {
        alarms.forEach { alarm ->
            val pos = LatLng(alarm.latitude, alarm.longitude)
            key(alarm.id, pos.latitude, pos.longitude) {
                Marker(
                    state = rememberMarkerState(position = pos),
                    title = alarm.name,
                    icon = BitmapDescriptorFactory.defaultMarker(
                        BitmapDescriptorFactory.HUE_RED,
                    ),
                    alpha = 1f,
                    zIndex = 6f,
                )
            }
            Circle(
                center = pos,
                radius = alarm.radius,
                fillColor = Color(0xFF0E7C72).copy(alpha = 0.12f),
                strokeColor = Color(0xFF0E7C72).copy(alpha = 0.8f),
                strokeWidth = 3f,
            )
        }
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
}

/** Seção Viagem da Home: roteiros com paradas e perigos no caminho. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TripHomeSection(
    onOpenItineraries: () -> Unit,
    onOpenDangers: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.trip_section_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                onClick = onOpenItineraries,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.weight(1f),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Route,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.itineraries_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        text = stringResource(R.string.itineraries_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Card(
                onClick = onOpenDangers,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.weight(1f),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Icon(
                        imageVector = Icons.Filled.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = stringResource(R.string.dangers_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        text = stringResource(R.string.dangers_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
