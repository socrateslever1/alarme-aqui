package com.socrateslever.alarmeaqui.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.location.Location
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.model.LatLng
import com.socrateslever.alarmeaqui.data.AlarmDataRepository
import com.socrateslever.alarmeaqui.data.DangerPoint
import com.socrateslever.alarmeaqui.data.Itinerary
import com.socrateslever.alarmeaqui.data.ItineraryStop
import com.socrateslever.alarmeaqui.data.PlaceHistoryEntry
import com.socrateslever.alarmeaqui.data.PlaceHistoryRepository
import com.socrateslever.alarmeaqui.data.PlaceHistoryStore
import com.socrateslever.alarmeaqui.data.TripRepository
import com.socrateslever.alarmeaqui.data.places.PlaceCandidate
import com.socrateslever.alarmeaqui.data.places.PlaceSearchService
import com.socrateslever.alarmeaqui.data.toTripStop
import com.socrateslever.alarmeaqui.service.GeoAlarmService
import com.socrateslever.alarmeaqui.trip.TripIntentCodec
import com.socrateslever.alarmeaqui.trip.haversineMeters
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

data class ItineraryWithStops(
    val itinerary: Itinerary,
    val stops: List<ItineraryStop>,
)

sealed interface TripMessage {
    data object AlreadyRunning : TripMessage
    data object AtFirstStop : TripMessage
    data object Started : TripMessage
    data object DangerMarked : TripMessage
    data object NoLocation : TripMessage
    data object SharedLimitReached : TripMessage
    data object SharedBaseOk : TripMessage
    data object SharedBaseFailed : TripMessage
    data object VoteSent : TripMessage
}

@HiltViewModel
class TripViewModel @Inject constructor(
    application: Application,
    private val tripRepository: TripRepository,
    private val alarmRepository: AlarmDataRepository,
    private val placeHistory: PlaceHistoryStore,
    private val placeSearch: PlaceSearchService,
) : AndroidViewModel(application) {

    val itineraries: StateFlow<List<ItineraryWithStops>> = combine(
        tripRepository.itineraries,
        tripRepository.allStops,
    ) { itineraries, stops ->
        itineraries.map { itinerary ->
            ItineraryWithStops(
                itinerary,
                stops.filter { it.itineraryId == itinerary.id }
                    .sortedBy { it.position },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val dangers: StateFlow<List<DangerPoint>> = tripRepository.dangers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<PlaceHistoryEntry>> = placeHistory.historyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _searchResults = MutableStateFlow<List<PlaceCandidate>>(emptyList())
    val searchResults: StateFlow<List<PlaceCandidate>> = _searchResults.asStateFlow()

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    private val _message = MutableStateFlow<TripMessage?>(null)
    val message: StateFlow<TripMessage?> = _message.asStateFlow()

    fun consumeMessage() {
        _message.value = null
    }

    fun filteredHistory(query: String): List<PlaceHistoryEntry> =
        PlaceHistoryRepository.filter(history.value, query)

    /** Busca Places (só quando o usuário pede; histórico é grátis). */
    fun searchOnline(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _searching.value = true
            _searchResults.value = runCatching { placeSearch.search(query) }
                .getOrDefault(emptyList())
            _searching.value = false
        }
    }

    fun clearSearch() {
        _searchResults.value = emptyList()
    }

    fun saveItinerary(
        itinerary: Itinerary,
        stops: List<ItineraryStop>,
        onSaved: () -> Unit,
    ) {
        viewModelScope.launch {
            tripRepository.saveItinerary(itinerary, stops)
            stops.forEach { stop ->
                placeHistory.record(stop.name, "", stop.latitude, stop.longitude)
            }
            onSaved()
        }
    }

    fun deleteItinerary(item: ItineraryWithStops) {
        viewModelScope.launch { tripRepository.deleteItinerary(item.itinerary) }
    }

    /**
     * Inicia o roteiro: um monitoramento por vez (alarme simples ou
     * roteiro). O serviço recebe as paradas e já aponta para a primeira.
     */
    fun startItinerary(item: ItineraryWithStops) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val activeItinerary = tripRepository.getActiveItinerary()
            val activeAlarm = alarmRepository.getAllAlarmsOneShot()
                .any { it.isEnabled }
            if (activeItinerary != null || activeAlarm) {
                _message.value = TripMessage.AlreadyRunning
                return@launch
            }
            val stops = item.stops.map { it.toTripStop() }
            if (stops.isEmpty()) return@launch

            val location = lastKnownLocation()
            val first = stops.first()
            if (location != null &&
                haversineMeters(
                    location.latitude, location.longitude,
                    first.latitude, first.longitude,
                ) <= first.radiusMeters
            ) {
                _message.value = TripMessage.AtFirstStop
                return@launch
            }

            tripRepository.activateItinerary(item.itinerary.id)
            val intent = Intent(context, GeoAlarmService::class.java).apply {
                action = GeoAlarmService.ACTION_START
                putExtra(GeoAlarmService.EXTRA_ITINERARY_ID, item.itinerary.id)
                putExtra(GeoAlarmService.EXTRA_ALARM_ID, item.itinerary.id)
                putExtra(GeoAlarmService.EXTRA_NAME, first.name)
                putExtra(GeoAlarmService.EXTRA_STOPS, TripIntentCodec.encode(stops))
                if (location != null) {
                    putExtra(GeoAlarmService.EXTRA_START_LAT, location.latitude)
                    putExtra(GeoAlarmService.EXTRA_START_LNG, location.longitude)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            _message.value = TripMessage.Started
        }
    }

    init {
        // Perigos compartilhados da região entram no cache ao abrir;
        // sem base configurada ou sem internet, fica o cache local.
        viewModelScope.launch {
            val location = lastKnownLocation()
            if (location != null) {
                tripRepository.syncSharedDangers(
                    location.latitude, location.longitude,
                )
            } else {
                tripRepository.pushPending()
            }
        }
    }

    val sharedBaseConfigured: Boolean get() = tripRepository.sharedBaseConfigured
    val sharedBaseUrl: String get() = tripRepository.sharedBaseUrl
    val sharedLastSyncAt: Long get() = tripRepository.sharedLastSyncAt

    fun saveSharedBaseConfig(url: String, anonKey: String) {
        tripRepository.saveSharedBaseConfig(url, anonKey)
        viewModelScope.launch {
            val ok = tripRepository.testSharedBase()
            if (ok) {
                val location = lastKnownLocation()
                if (location != null) {
                    tripRepository.syncSharedDangers(
                        location.latitude, location.longitude,
                    )
                } else {
                    tripRepository.pushPending()
                }
            }
            _message.value = if (ok) {
                TripMessage.SharedBaseOk
            } else {
                TripMessage.SharedBaseFailed
            }
        }
    }

    fun voteDanger(danger: DangerPoint, confirm: Boolean) {
        viewModelScope.launch {
            tripRepository.voteDanger(danger, confirm)
            _message.value = TripMessage.VoteSent
        }
    }

    fun saveDanger(danger: DangerPoint) {
        viewModelScope.launch {
            if (danger.shared && danger.remoteId == null &&
                !com.socrateslever.alarmeaqui.trip.SharedDangerLogic
                    .canShareToday(tripRepository.sharedTodayCount())
            ) {
                // Limite do dia: salva só para ele, sem perder a marcação.
                tripRepository.saveDanger(
                    danger.copy(shared = false, pendingSync = false),
                )
                _message.value = TripMessage.SharedLimitReached
                return@launch
            }
            tripRepository.saveDanger(danger)
        }
    }

    fun updateDanger(danger: DangerPoint) {
        viewModelScope.launch { tripRepository.updateDanger(danger) }
    }

    fun deleteDanger(danger: DangerPoint) {
        viewModelScope.launch { tripRepository.deleteDanger(danger) }
    }

    /** Um toque: marca perigo na posição atual, raio padrão de 1 km. */
    fun markDangerHere(defaultName: String) {
        viewModelScope.launch {
            val location = lastKnownLocation()
            if (location == null) {
                _message.value = TripMessage.NoLocation
                return@launch
            }
            tripRepository.saveDanger(
                DangerPoint(
                    name = defaultName,
                    latitude = location.latitude,
                    longitude = location.longitude,
                    radiusMeters = 1_000.0,
                    shared = true,
                )
            )
            _message.value = TripMessage.DangerMarked
        }
    }

    suspend fun currentPosition(): LatLng? =
        lastKnownLocation()?.let { LatLng(it.latitude, it.longitude) }

    @Suppress("MissingPermission")
    private suspend fun lastKnownLocation(): Location? = runCatching {
        suspendCancellableCoroutine { continuation ->
            LocationServices.getFusedLocationProviderClient(
                getApplication<Application>()
            ).lastLocation
                .addOnSuccessListener { location ->
                    if (continuation.isActive) continuation.resume(location)
                }
                .addOnFailureListener {
                    if (continuation.isActive) continuation.resume(null)
                }
        }
    }.getOrNull()
}
