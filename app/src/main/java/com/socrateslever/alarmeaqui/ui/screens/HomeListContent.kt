package com.socrateslever.alarmeaqui.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.Alarm
import com.socrateslever.alarmeaqui.data.AlarmSchedule
import com.socrateslever.alarmeaqui.data.AppTheme
import com.socrateslever.alarmeaqui.data.DistanceUnitSystem
import com.socrateslever.alarmeaqui.ui.theme.LocalAppTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.socrateslever.alarmeaqui.data.ScheduleWithAlarm
import com.socrateslever.alarmeaqui.ui.components.AlarmList
import com.socrateslever.alarmeaqui.ui.theme.GeoAlarmTheme
import com.socrateslever.alarmeaqui.ui.viewmodel.HomeListUiState

private enum class HomeListContentState {
    Loading,
    Empty,
    Content,
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
) {
    val targetState = when {
        state.isLoading -> HomeListContentState.Loading
        state.alarms.isEmpty() && state.schedules.isEmpty() -> HomeListContentState.Empty
        else -> HomeListContentState.Content
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (LocalAppTheme.current == AppTheme.MAPA_TOTAL) {
            FullMapBackground(alarms = state.alarms)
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
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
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
                    }
                }

                HomeListContentState.Content -> {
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
                    )
                }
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
private fun FullMapBackground(alarms: List<Alarm>) {
    val first = alarms.firstOrNull { it.isEnabled } ?: alarms.firstOrNull()
    val center = remember(first?.id) {
        if (first != null) LatLng(first.latitude, first.longitude)
        else LatLng(-3.1190275, -60.0217314) // Manaus
    }
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(center, 12f)
    }
    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = cameraPositionState,
        properties = MapProperties(isMyLocationEnabled = false),
        uiSettings = MapUiSettings(
            zoomControlsEnabled = false,
            myLocationButtonEnabled = false,
            scrollGesturesEnabled = false,
            zoomGesturesEnabled = false,
            tiltGesturesEnabled = false,
            rotationGesturesEnabled = false,
        ),
    ) {
        alarms.forEach { alarm ->
            val pos = LatLng(alarm.latitude, alarm.longitude)
            Marker(state = MarkerState(position = pos), title = alarm.name)
            Circle(
                center = pos,
                radius = alarm.radius,
                fillColor = Color(0xFF0E7C72).copy(alpha = 0.12f),
                strokeColor = Color(0xFF0E7C72).copy(alpha = 0.8f),
                strokeWidth = 3f,
            )
        }
    }
}
