package com.socrateslever.alarmeaqui.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.model.LatLng
import com.socrateslever.alarmeaqui.data.ClockAlarm
import com.socrateslever.alarmeaqui.data.Countdown
import com.socrateslever.alarmeaqui.data.CountdownKind
import com.socrateslever.alarmeaqui.data.ForgotItem
import com.socrateslever.alarmeaqui.data.TimeRepository
import com.socrateslever.alarmeaqui.service.ForgotGeofenceManager
import com.socrateslever.alarmeaqui.time.TimeScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

@HiltViewModel
class TimeViewModel @Inject constructor(
    application: Application,
    private val repository: TimeRepository,
) : AndroidViewModel(application) {

    private val scheduler = TimeScheduler(application)
    private val forgotGeofences = ForgotGeofenceManager(application)

    val clockAlarms: StateFlow<List<ClockAlarm>> = repository.clockAlarms
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val countdowns: StateFlow<List<Countdown>> = repository.runningCountdowns
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val forgotItems: StateFlow<List<ForgotItem>> = repository.forgotItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun saveClockAlarm(alarm: ClockAlarm) {
        viewModelScope.launch {
            repository.saveClockAlarm(alarm)
            scheduler.scheduleClockAlarm(alarm)
        }
    }

    fun toggleClockAlarm(alarm: ClockAlarm, enabled: Boolean) {
        viewModelScope.launch {
            val updated = alarm.copy(isEnabled = enabled)
            repository.updateClockAlarm(updated)
            scheduler.scheduleClockAlarm(updated)
        }
    }

    fun deleteClockAlarm(alarm: ClockAlarm) {
        viewModelScope.launch {
            scheduler.cancelClockAlarm(alarm.id)
            repository.deleteClockAlarm(alarm)
        }
    }

    /** Temporizador rápido (comida no fogo) ou nomeado. */
    fun startTimer(name: String, minutes: Int) {
        if (minutes <= 0) return
        viewModelScope.launch {
            val countdown = Countdown(
                name = name,
                kind = CountdownKind.COZINHA.name,
                durationSeconds = minutes * 60L,
                endsAtMillis = System.currentTimeMillis() + minutes * 60_000L,
            )
            repository.saveCountdown(countdown)
            scheduler.scheduleCountdown(countdown)
        }
    }

    fun cancelCountdown(countdown: Countdown) {
        viewModelScope.launch {
            scheduler.cancelCountdown(countdown.id)
            repository.deleteCountdown(countdown)
        }
    }

    fun saveForgotItem(item: ForgotItem) {
        viewModelScope.launch {
            repository.saveForgotItem(item)
            forgotGeofences.syncAll()
        }
    }

    /**
     * Liga/desliga o item: ligado arma a cerca de saída e, se tiver
     * temporizador nomeado, a contagem começa junto.
     */
    fun toggleForgotItem(item: ForgotItem, on: Boolean) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val updated = item.copy(
                isOn = on,
                armedAtMillis = if (on) now else 0L,
            )
            repository.updateForgotItem(updated)

            // Temporizador antigo do item sempre sai de cena.
            repository.runningCountdownsOnce()
                .filter { it.forgotItemId == item.id }
                .forEach { old ->
                    scheduler.cancelCountdown(old.id)
                    repository.deleteCountdown(old)
                }
            if (on && item.timerMinutes > 0) {
                val countdown = Countdown(
                    name = item.name,
                    kind = CountdownKind.ESQUECI.name,
                    durationSeconds = item.timerMinutes * 60L,
                    endsAtMillis = now + item.timerMinutes * 60_000L,
                    forgotItemId = item.id,
                )
                repository.saveCountdown(countdown)
                scheduler.scheduleCountdown(countdown)
            }
            forgotGeofences.syncAll()
        }
    }

    fun deleteForgotItem(item: ForgotItem) {
        viewModelScope.launch {
            repository.runningCountdownsOnce()
                .filter { it.forgotItemId == item.id }
                .forEach { old ->
                    scheduler.cancelCountdown(old.id)
                    repository.deleteCountdown(old)
                }
            repository.deleteForgotItem(item)
            forgotGeofences.syncAll()
        }
    }

    @Suppress("MissingPermission")
    suspend fun currentPosition(): LatLng? = runCatching {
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
    }.getOrNull()?.let { LatLng(it.latitude, it.longitude) }
}
