package com.socrateslever.alarmeaqui.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
    val properties = remember(appTheme) {
        MapProperties(
            isMyLocationEnabled = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED,
            mapStyleOptions = if (appTheme == AppTheme.NOITE) {
                MapStyleOptions.loadRawResourceStyle(context, R.raw.map_style_dark)
            } else {
                null
            },
        )
    }
    Box(modifier = modifier.clip(RoundedCornerShape(20.dp))) {
        key(appTheme) {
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

    LaunchedEffect(Unit) { mapCenter = viewModel.currentPosition() }
    LaunchedEffect(message) {
        when (message) {
            TripMessage.DangerMarked -> {
                Toast.makeText(
                    context, R.string.danger_marked_here, Toast.LENGTH_SHORT,
                ).show()
                viewModel.consumeMessage()
            }
            TripMessage.NoLocation -> {
                Toast.makeText(
                    context, R.string.danger_no_location, Toast.LENGTH_LONG,
                ).show()
                viewModel.consumeMessage()
            }
            else -> Unit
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
                        .height(230.dp),
                    markers = dangers.map {
                        LatLng(it.latitude, it.longitude) to it.name
                    },
                    circles = dangers.filter { it.isActive }.map {
                        Triple(
                            LatLng(it.latitude, it.longitude),
                            it.radiusMeters,
                            Color(0xFFBA2B1E),
                        )
                    },
                    center = mapCenter,
                    onMapTap = { position ->
                        editing = DangerPoint(
                            name = "",
                            latitude = position.latitude,
                            longitude = position.longitude,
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
            if (dangers.isEmpty()) {
                item {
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
            }
            items(dangers, key = { it.id }) { danger ->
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
                                    danger.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    listOf(
                                        radiusLabel(danger.radiusMeters),
                                        danger.note,
                                    ).filter { it.isNotBlank() }
                                        .joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Switch(
                                checked = danger.isActive,
                                onCheckedChange = { active ->
                                    viewModel.updateDanger(
                                        danger.copy(isActive = active)
                                    )
                                },
                            )
                        }
                        Text(
                            stringResource(R.string.danger_active),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { editing = danger }) {
                                Icon(
                                    Icons.Filled.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.common_edit))
                            }
                            IconButton(onClick = { pendingDelete = danger }) {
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
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    editing?.let { danger ->
        DangerEditDialog(
            initial = danger,
            onDismiss = { editing = null },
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
private fun DangerEditDialog(
    initial: DangerPoint,
    onDismiss: () -> Unit,
    onSave: (DangerPoint) -> Unit,
) {
    var name by remember(initial.id) { mutableStateOf(initial.name) }
    var note by remember(initial.id) { mutableStateOf(initial.note) }
    var radius by remember(initial.id) { mutableStateOf(initial.radiusMeters) }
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.danger_name)) },
                    placeholder = { Text(stringResource(R.string.danger_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.danger_note)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.danger_radius),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                RadiusChips(selected = radius, onSelect = { radius = it })
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        initial.copy(
                            name = name.trim(),
                            note = note.trim(),
                            radiusMeters = radius,
                        )
                    )
                },
                enabled = name.isNotBlank(),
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
