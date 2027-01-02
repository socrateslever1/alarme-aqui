package com.socrateslever.alarmeaqui.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberMarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.AppTheme
import com.socrateslever.alarmeaqui.data.DangerPoint
import com.socrateslever.alarmeaqui.data.Itinerary
import com.socrateslever.alarmeaqui.data.ItineraryStop
import com.socrateslever.alarmeaqui.trip.DangerCategory
import com.socrateslever.alarmeaqui.trip.SharedDangerLogic
import com.socrateslever.alarmeaqui.trip.ItineraryLogic
import com.socrateslever.alarmeaqui.ui.theme.LocalAppTheme
import com.socrateslever.alarmeaqui.ui.viewmodel.ItineraryWithStops
import com.socrateslever.alarmeaqui.ui.viewmodel.TripMessage
import com.socrateslever.alarmeaqui.ui.viewmodel.TripViewModel

private val RADIUS_OPTIONS = listOf(200.0, 500.0, 1_000.0, 2_000.0, 5_000.0)

internal fun radiusLabel(radiusMeters: Double): String = when {
    radiusMeters < 1_000 -> "${radiusMeters.toInt()} m"
    radiusMeters == 1_000.0 -> "1 km"
    else -> "${(radiusMeters / 1_000).toInt()} km"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripTopBar(title: String, subtitle: String, onBack: () -> Unit) {
    TopAppBar(
        title = {
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.common_close),
                )
            }
        },
    )
}

/** Mapa compacto e legível nos 3 temas; toque marca o ponto. */
@Composable
internal fun TripMap(
    modifier: Modifier = Modifier,
    markers: List<Pair<LatLng, String>>,
    circles: List<Triple<LatLng, Double, Color>> = emptyList(),
    center: LatLng? = null,
    onMapTap: ((LatLng) -> Unit)? = null,
    draggablePin: LatLng? = null,
    onPinMoved: ((LatLng) -> Unit)? = null,
) {
    val context = LocalContext.current
    val appTheme = LocalAppTheme.current
    val fallback = LatLng(-3.1190275, -60.0217314) // Manaus
    val initial = center ?: markers.firstOrNull()?.first ?: fallback
    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(initial, 12f)
    }
    LaunchedEffect(center) {
        if (center != null) {
            runCatching {
                cameraState.animate(CameraUpdateFactory.newLatLngZoom(center, 13f))
            }
        }
    }
    val appDark = com.socrateslever.alarmeaqui.ui.theme.LocalAppDark.current
    val properties = remember(appTheme, appDark) {
        MapProperties(
            isMyLocationEnabled = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED,
            mapStyleOptions = if (appDark) {
                MapStyleOptions.loadRawResourceStyle(context, R.raw.map_style_dark)
            } else {
                null
            },
        )
    }
    Box(modifier = modifier.clip(RoundedCornerShape(20.dp))) {
        key(appTheme, appDark) {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraState,
                properties = properties,
                uiSettings = MapUiSettings(
                    zoomControlsEnabled = false,
                    myLocationButtonEnabled = false,
                    tiltGesturesEnabled = false,
                    rotationGesturesEnabled = false,
                ),
                onMapClick = { position -> onMapTap?.invoke(position) },
            ) {
                markers.forEach { (position, title) ->
                    key(title, position.latitude, position.longitude) {
                        Marker(
                            state = rememberMarkerState(position = position),
                            title = title,
                            alpha = 1f,
                            zIndex = 6f,
                        )
                    }
                }
                if (draggablePin != null) {
                    val pinState = rememberMarkerState(position = draggablePin)
                    LaunchedEffect(draggablePin) {
                        if (pinState.position != draggablePin) {
                            pinState.position = draggablePin
                        }
                    }
                    LaunchedEffect(pinState.position) {
                        if (pinState.position != draggablePin) {
                            onPinMoved?.invoke(pinState.position)
                        }
                    }
                    Marker(
                        state = pinState,
                        title = draggablePin.let { "" },
                        draggable = true,
                        alpha = 1f,
                        zIndex = 10f,
                    )
                }
                circles.forEach { (position, radius, color) ->
                    Circle(
                        center = position,
                        radius = radius,
                        fillColor = color.copy(alpha = 0.14f),
                        strokeColor = color.copy(alpha = 0.85f),
                        strokeWidth = 3f,
                    )
                }
            }
        }
    }
}

@Composable
private fun RadiusChips(
    selected: Double,
    onSelect: (Double) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        RADIUS_OPTIONS.forEach { option ->
            FilterChip(
                selected = selected == option,
                onClick = { onSelect(option) },
                label = { Text(radiusLabel(option)) },
            )
        }
    }
}

// ---------------------------------------------------------------------
// Roteiros
// ---------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItinerariesScreen(
    onBack: () -> Unit,
    onEdit: (String?) -> Unit,
    onStarted: () -> Unit,
    viewModel: TripViewModel = hiltViewModel(),
) {
    val itineraries by viewModel.itineraries.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingStart by remember { mutableStateOf<ItineraryWithStops?>(null) }
    var pendingDelete by remember { mutableStateOf<ItineraryWithStops?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val item = pendingStart
        pendingStart = null
        if (item != null &&
            grants[Manifest.permission.ACCESS_FINE_LOCATION] == true
        ) {
            viewModel.startItinerary(item)
        }
    }

    LaunchedEffect(message) {
        when (message) {
            TripMessage.Started -> {
                Toast.makeText(
                    context, R.string.itinerary_started, Toast.LENGTH_SHORT,
                ).show()
                viewModel.consumeMessage()
                onStarted()
            }
            TripMessage.AlreadyRunning -> {
                Toast.makeText(
                    context, R.string.itinerary_already_running, Toast.LENGTH_LONG,
                ).show()
                viewModel.consumeMessage()
            }
            TripMessage.AtFirstStop -> {
                Toast.makeText(
                    context, R.string.itinerary_at_first_stop, Toast.LENGTH_LONG,
                ).show()
                viewModel.consumeMessage()
            }
            else -> Unit
        }
    }

    Scaffold(
        topBar = {
            TripTopBar(
                title = stringResource(R.string.itineraries_title),
                subtitle = stringResource(R.string.itineraries_subtitle),
                onBack = onBack,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (itineraries.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Route,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    stringResource(R.string.itinerary_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }
            items(itineraries, key = { it.itinerary.id }) { item ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            item.itinerary.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            stringResource(
                                R.string.itinerary_stops_count,
                                item.stops.size,
                                item.stops.lastOrNull()?.name.orEmpty(),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.stops.isNotEmpty()) {
                            Text(
                                item.stops.joinToString(" → ") { it.name },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = {
                                    val hasLocation = ContextCompat
                                        .checkSelfPermission(
                                            context,
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                        ) == PackageManager.PERMISSION_GRANTED
                                    if (hasLocation) {
                                        viewModel.startItinerary(item)
                                    } else {
                                        pendingStart = item
                                        permissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                                Manifest.permission.POST_NOTIFICATIONS,
                                            )
                                        )
                                    }
                                },
                                enabled = item.stops.size >= 2 &&
                                    !item.itinerary.isActive,
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.itinerary_start))
                            }
                            OutlinedButton(onClick = { onEdit(item.itinerary.id) }) {
                                Icon(
                                    Icons.Filled.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.common_edit))
                            }
                            IconButton(onClick = { pendingDelete = item }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = stringResource(
                                        R.string.itinerary_delete
                                    ),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
            item {
                Button(
                    onClick = { onEdit(null) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.itinerary_new))
                }
            }
        }
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.itinerary_delete)) },
            text = { Text(stringResource(R.string.itinerary_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteItinerary(item)
                    pendingDelete = null
                }) {
                    Text(
                        stringResource(R.string.common_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItineraryEditScreen(
    itineraryId: String?,
    onBack: () -> Unit,
    viewModel: TripViewModel = hiltViewModel(),
) {
    val itineraries by viewModel.itineraries.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val searching by viewModel.searching.collectAsStateWithLifecycle()

    var name by remember { mutableStateOf("") }
    val stops = remember { mutableStateListOf<ItineraryStop>() }
    var loaded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var mapCenter by remember { mutableStateOf<LatLng?>(null) }

    val needName = stringResource(R.string.itinerary_need_name)
    val needStops = stringResource(R.string.itinerary_need_two_stops)

    LaunchedEffect(itineraries) {
        if (loaded) return@LaunchedEffect
        if (itineraryId == null) {
            loaded = true
            return@LaunchedEffect
        }
        val item = itineraries.firstOrNull { it.itinerary.id == itineraryId }
            ?: return@LaunchedEffect
        name = item.itinerary.name
        stops.clear()
        stops.addAll(item.stops)
        mapCenter = item.stops.firstOrNull()?.let { LatLng(it.latitude, it.longitude) }
        loaded = true
    }
    LaunchedEffect(Unit) {
        if (mapCenter == null) {
            mapCenter = viewModel.currentPosition()
        }
    }

    val filteredHistory = remember(history, query) {
        viewModel.filteredHistory(query).take(5)
    }

    fun addStop(stopName: String, position: LatLng) {
        stops.add(
            ItineraryStop(
                itineraryId = itineraryId.orEmpty(),
                position = stops.size,
                name = stopName,
                latitude = position.latitude,
                longitude = position.longitude,
                radiusMeters = 500.0,
            )
        )
        mapCenter = position
        query = ""
        viewModel.clearSearch()
        errorText = null
    }

    Scaffold(
        topBar = {
            TripTopBar(
                title = stringResource(
                    if (itineraryId == null) R.string.itinerary_new
                    else R.string.itinerary_edit
                ),
                subtitle = stringResource(R.string.itinerary_add_hint),
                onBack = onBack,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.itinerary_name)) },
                    placeholder = { Text(stringResource(R.string.itinerary_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                TripMap(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    markers = stops.map {
                        LatLng(it.latitude, it.longitude) to it.name
                    },
                    circles = stops.map {
                        Triple(
                            LatLng(it.latitude, it.longitude),
                            it.radiusMeters,
                            Color(0xFF0E7C72),
                        )
                    },
                    center = mapCenter,
                    onMapTap = { position ->
                        addStop(
                            "Parada ${stops.size + 1}",
                            position,
                        )
                    },
                )
                Text(
                    stringResource(R.string.itinerary_tap_map_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text(stringResource(R.string.itinerary_search_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = { viewModel.searchOnline(query) },
                        enabled = query.isNotBlank() && !searching,
                    ) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.itinerary_search_online))
                    }
                }
            }
            if (filteredHistory.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.itinerary_history),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(filteredHistory, key = { "hist_" + it.key }) { entry ->
                    Card(
                        onClick = {
                            addStop(entry.name, LatLng(entry.latitude, entry.longitude))
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    entry.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (entry.address.isNotBlank()) {
                                    Text(
                                        entry.address,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (searchResults.isNotEmpty()) {
                items(searchResults, key = { "place_" + it.id }) { candidate ->
                    Card(
                        onClick = { addStop(candidate.name, candidate.location) },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    candidate.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (candidate.address.isNotBlank()) {
                                    Text(
                                        candidate.address,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.itinerary_stops),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            itemsIndexed(stops, key = { _, stop -> stop.id }) { index, stop ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            OutlinedTextField(
                                value = stop.name,
                                onValueChange = { value ->
                                    stops[index] = stop.copy(name = value)
                                },
                                label = {
                                    Text(stringResource(R.string.itinerary_stop_name))
                                },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.itinerary_radius),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        RadiusChips(
                            selected = stop.radiusMeters,
                            onSelect = { radius ->
                                stops[index] = stop.copy(radiusMeters = radius)
                            },
                        )
                        Row(
                            horizontalArrangement = Arrangement.End,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            IconButton(
                                onClick = {
                                    val moved = ItineraryLogic.move(
                                        stops.toList(), index, index - 1,
                                    )
                                    stops.clear()
                                    stops.addAll(moved)
                                },
                                enabled = index > 0,
                            ) {
                                Icon(
                                    Icons.Filled.ArrowUpward,
                                    contentDescription = stringResource(
                                        R.string.itinerary_move_up
                                    ),
                                )
                            }
                            IconButton(
                                onClick = {
                                    val moved = ItineraryLogic.move(
                                        stops.toList(), index, index + 1,
                                    )
                                    stops.clear()
                                    stops.addAll(moved)
                                },
                                enabled = index < stops.lastIndex,
                            ) {
                                Icon(
                                    Icons.Filled.ArrowDownward,
                                    contentDescription = stringResource(
                                        R.string.itinerary_move_down
                                    ),
                                )
                            }
                            IconButton(onClick = { stops.removeAt(index) }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = stringResource(
                                        R.string.itinerary_remove_stop
                                    ),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
            errorText?.let { error ->
                item {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            item {
                Button(
                    onClick = {
                        when {
                            name.isBlank() -> errorText = needName
                            stops.size < 2 -> errorText = needStops
                            stops.any { it.name.isBlank() } -> errorText = needName
                            else -> {
                                val existing = itineraries
                                    .firstOrNull { it.itinerary.id == itineraryId }
                                    ?.itinerary
                                val itinerary = existing?.copy(name = name.trim())
                                    ?: Itinerary(name = name.trim())
                                viewModel.saveItinerary(
                                    itinerary,
                                    stops.toList(),
                                ) { onBack() }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.itinerary_save))
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------
// Perigos
// ---------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DangersScreen(
    onBack: () -> Unit,
    viewModel: TripViewModel = hiltViewModel(),
) {
    val dangers by viewModel.dangers.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var mapCenter by remember { mutableStateOf<LatLng?>(null) }
    var editing by remember { mutableStateOf<DangerPoint?>(null) }
    var pendingDelete by remember { mutableStateOf<DangerPoint?>(null) }
    val defaultDangerName = stringResource(R.string.danger_default_name)
    val now = System.currentTimeMillis()
    val mine = dangers.filter { it.isMine }
    val sharedByOthers = dangers.filter { danger ->
        !danger.isMine && SharedDangerLogic.isVisible(
            DangerCategory.fromName(danger.category),
            danger.lastConfirmedAt.takeIf { it > 0 } ?: danger.createdAt,
            danger.confirmations, danger.reports, now,
        )
    }

    LaunchedEffect(Unit) { mapCenter = viewModel.currentPosition() }
    LaunchedEffect(message) {
        val textRes = when (message) {
            TripMessage.DangerMarked -> R.string.danger_marked_here
            TripMessage.NoLocation -> R.string.danger_no_location
            TripMessage.SharedLimitReached -> R.string.danger_limit_reached
            TripMessage.SharedBaseOk -> R.string.danger_base_ok
            TripMessage.SharedBaseFailed -> R.string.danger_base_failed
            TripMessage.VoteSent -> R.string.danger_vote_sent
            else -> null
        }
        if (textRes != null) {
            Toast.makeText(context, textRes, Toast.LENGTH_LONG).show()
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        topBar = {
            TripTopBar(
                title = stringResource(R.string.dangers_title),
                subtitle = stringResource(R.string.dangers_subtitle),
                onBack = onBack,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                TripMap(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    markers = (mine + sharedByOthers).map {
                        LatLng(it.latitude, it.longitude) to it.name
                    },
                    circles = (mine + sharedByOthers)
                        .filter { it.isActive }.map {
                            Triple(
                                LatLng(it.latitude, it.longitude),
                                it.radiusMeters,
                                if (it.isMine) {
                                    Color(0xFFBA2B1E)
                                } else {
                                    Color(0xFFB7791F)
                                },
                            )
                        },
                    center = mapCenter,
                    draggablePin = editing?.let {
                        LatLng(it.latitude, it.longitude)
                    },
                    onPinMoved = { position ->
                        editing = editing?.copy(
                            latitude = position.latitude,
                            longitude = position.longitude,
                        )
                    },
                    onMapTap = { position ->
                        editing = DangerPoint(
                            name = "",
                            latitude = position.latitude,
                            longitude = position.longitude,
                            shared = true,
                        )
                    },
                )
                Text(
                    stringResource(R.string.danger_tap_map_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            item {
                Button(
                    onClick = { viewModel.markDangerHere(defaultDangerName) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.MyLocation, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.danger_mark_here))
                }
            }
            item {
                SharedBaseCard(viewModel)
            }
            item {
                Text(
                    stringResource(R.string.danger_mine_section),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (mine.isEmpty()) {
                item { DangerEmptyCard() }
            }
            items(mine, key = { it.id }) { danger ->
                MyDangerCard(
                    danger = danger,
                    onToggle = { active ->
                        viewModel.updateDanger(danger.copy(isActive = active))
                    },
                    onEdit = { editing = danger },
                    onDelete = { pendingDelete = danger },
                )
            }
            item {
                Text(
                    stringResource(R.string.danger_shared_section),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (sharedByOthers.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.danger_shared_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(sharedByOthers, key = { it.id }) { danger ->
                SharedDangerCard(
                    danger = danger,
                    onConfirm = { viewModel.voteDanger(danger, confirm = true) },
                    onReport = { viewModel.voteDanger(danger, confirm = false) },
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    editing?.let { danger ->
        DangerEditDialog(
            initial = danger,
            onDismiss = { editing = null },
            onPositionChange = { position ->
                editing = danger.copy(
                    latitude = position.latitude,
                    longitude = position.longitude,
                )
            },
            onSave = { saved ->
                if (dangers.any { it.id == saved.id }) {
                    viewModel.updateDanger(saved)
                } else {
                    viewModel.saveDanger(saved)
                }
                editing = null
            },
        )
    }
    pendingDelete?.let { danger ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.danger_delete)) },
            text = { Text(stringResource(R.string.danger_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteDanger(danger)
                    pendingDelete = null
                }) {
                    Text(
                        stringResource(R.string.common_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun DangerEmptyCard() {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.danger_empty),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun dangerSubtitle(danger: DangerPoint): String {
    val category = DangerCategory.fromName(danger.category).labelPt
    val age = stringResource(
        R.string.danger_marked_age,
        SharedDangerLogic.ageLabelPt(
            danger.createdAt, System.currentTimeMillis(),
        ),
    )
    return listOf(
        category,
        radiusLabel(danger.radiusMeters),
        age,
        danger.note,
    ).filter { it.isNotBlank() }.joinToString(" · ")
}

@Composable
private fun MyDangerCard(
    danger: DangerPoint,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = if (danger.isActive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        danger.name.ifBlank {
                            DangerCategory.fromName(danger.category).labelPt
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        dangerSubtitle(danger),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(
                            when {
                                danger.pendingSync ->
                                    R.string.danger_pending_sync
                                danger.shared -> R.string.danger_shared_badge
                                else -> R.string.danger_only_me_badge
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Switch(
                    checked = danger.isActive,
                    onCheckedChange = onToggle,
                )
            }
            Text(
                stringResource(R.string.danger_active),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit) {
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.common_edit))
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = stringResource(
                            R.string.danger_delete
                        ),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun SharedDangerCard(
    danger: DangerPoint,
    onConfirm: () -> Unit,
    onReport: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = Color(0xFFB7791F),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        danger.name.ifBlank {
                            DangerCategory.fromName(danger.category).labelPt
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        dangerSubtitle(danger),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(
                            R.string.danger_confirmed_count,
                            danger.confirmations,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onConfirm) {
                    Text(stringResource(R.string.danger_confirm_still))
                }
                OutlinedButton(onClick = onReport) {
                    Text(stringResource(R.string.danger_report_gone))
                }
            }
        }
    }
}

@Composable
private fun SharedBaseCard(viewModel: TripViewModel) {
    var expanded by remember { mutableStateOf(!viewModel.sharedBaseConfigured) }
    var url by remember { mutableStateOf(viewModel.sharedBaseUrl) }
    var key by remember { mutableStateOf("") }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.danger_base_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (!viewModel.sharedBaseConfigured) {
                            stringResource(R.string.danger_base_hint)
                        } else if (viewModel.sharedLastSyncAt > 0) {
                            stringResource(
                                R.string.danger_base_connected,
                                SharedDangerLogic.ageLabelPt(
                                    viewModel.sharedLastSyncAt,
                                    System.currentTimeMillis(),
                                ),
                            )
                        } else {
                            stringResource(R.string.danger_base_never_synced)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(
                        stringResource(
                            if (expanded) R.string.common_cancel
                            else R.string.common_edit,
                        ),
                    )
                }
            }
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.danger_base_url)) },
                    placeholder = { Text(stringResource(R.string.danger_base_url_example)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text(stringResource(R.string.danger_base_key)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { viewModel.saveSharedBaseConfig(url, key) },
                    enabled = url.isNotBlank() && key.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.danger_base_save_test))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DangerEditDialog(
    initial: DangerPoint,
    onDismiss: () -> Unit,
    onPositionChange: (LatLng) -> Unit,
    onSave: (DangerPoint) -> Unit,
) {
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var note by remember(initial.id) { mutableStateOf(initial.note) }
    var radius by remember(initial.id) { mutableStateOf(initial.radiusMeters) }
    var category by remember(initial.id) {
        mutableStateOf(DangerCategory.fromName(initial.category))
    }
    var shared by remember(initial.id) { mutableStateOf(initial.shared) }
    val position = LatLng(initial.latitude, initial.longitude)
    val initialPosition = remember(initial.id) { position }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial.name.isBlank()) R.string.danger_mark_here
                    else R.string.danger_edit
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TripMap(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    markers = emptyList(),
                    circles = listOf(
                        Triple(position, radius, Color(0xFFBA2B1E)),
                    ),
                    center = initialPosition,
                    draggablePin = position,
                    onPinMoved = onPositionChange,
                    onMapTap = onPositionChange,
                )
                Text(
                    stringResource(R.string.danger_drag_pin_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.danger_category),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DangerCategory.entries.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { option ->
                            FilterChip(
                                selected = category == option,
                                onClick = { category = option },
                                label = { Text(option.labelPt) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.danger_name)) },
                    placeholder = { Text(category.labelPt) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = {
                        note = it.take(SharedDangerLogic.MAX_NOTE_LENGTH)
                    },
                    label = {
                        Text(
                            stringResource(
                                if (shared) R.string.danger_note_public_hint
                                else R.string.danger_note,
                            ),
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.danger_radius),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                RadiusChips(selected = radius, onSelect = { radius = it })
                Text(
                    stringResource(R.string.danger_share_title),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = shared,
                        onClick = { shared = true },
                        label = {
                            Text(stringResource(R.string.danger_share_everyone))
                        },
                    )
                }
                Text(
                    stringResource(R.string.danger_share_everyone_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !shared,
                        onClick = { shared = false },
                        label = {
                            Text(stringResource(R.string.danger_share_only_me))
                        },
                    )
                }
                Text(
                    stringResource(R.string.danger_share_only_me_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        initial.copy(
                            name = name.trim().ifBlank { category.labelPt },
                            note = note.trim(),
                            radiusMeters = radius,
                            category = category.name,
                            shared = shared,
                        )
                    )
                },
            ) {
                Text(stringResource(R.string.danger_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
