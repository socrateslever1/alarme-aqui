package com.socrateslever.alarmeaqui.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.socrateslever.alarmeaqui.data.BleDevice
import com.socrateslever.alarmeaqui.data.HomeWifi
import com.socrateslever.alarmeaqui.data.NetworkDevice
import com.socrateslever.alarmeaqui.data.PresenceHistoryEntry
import com.socrateslever.alarmeaqui.data.PresenceRepository
import com.socrateslever.alarmeaqui.presence.NetworkDeviceStatus
import com.socrateslever.alarmeaqui.presence.PresenceMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class PresenceViewModel @Inject constructor(
    application: Application,
    private val repository: PresenceRepository,
) : AndroidViewModel(application) {

    val bleDevices: StateFlow<List<BleDevice>> = repository.bleDevices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val homeWifi: StateFlow<HomeWifi?> = repository.homeWifi
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val networkDevices: StateFlow<List<NetworkDevice>> = repository.networkDevices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<PresenceHistoryEntry>> = repository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _foundDevices = MutableStateFlow<List<PresenceMonitor.FoundDevice>>(emptyList())
    val foundDevices: StateFlow<List<PresenceMonitor.FoundDevice>> = _foundDevices

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning

    private val _scanFinishedEmpty = MutableStateFlow(false)
    val scanFinishedEmpty: StateFlow<Boolean> = _scanFinishedEmpty

    private val _isSweeping = MutableStateFlow(false)
    val isSweeping: StateFlow<Boolean> = _isSweeping

    private val _currentSsid = MutableStateFlow<String?>(null)
    val currentSsid: StateFlow<String?> = _currentSsid

    private var scanJob: Job? = null

    init {
        refreshWifi()
    }

    fun refreshWifi() {
        _currentSsid.value = PresenceMonitor.currentSsid(getApplication())
    }

    /** Busca da tela de cadastro: 12s, lista ao vivo ordenada por sinal. */
    fun startScan() {
        if (_isScanning.value) return
        _foundDevices.value = emptyList()
        _scanFinishedEmpty.value = false
        _isScanning.value = true
        scanJob = viewModelScope.launch {
            val found = linkedMapOf<String, PresenceMonitor.FoundDevice>()
            PresenceMonitor.scanBle(getApplication(), durationMillis = 12_000L) { device ->
                val previous = found[device.address]
                found[device.address] = device.copy(
                    name = device.name ?: previous?.name,
                    rssi = maxOf(device.rssi, previous?.rssi ?: device.rssi),
                )
                _foundDevices.value = found.values.sortedByDescending { it.rssi }
            }
            _isScanning.value = false
            _scanFinishedEmpty.value = found.isEmpty()
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _isScanning.value = false
    }

    fun saveBleDevice(device: BleDevice) {
        viewModelScope.launch {
            // Cadastro/edição zera a base: primeira leitura não avisa.
            repository.saveBleDevice(
                device.copy(
                    lastState = "UNKNOWN",
                    pendingSinceMillis = 0L,
                )
            )
            PresenceMonitor.ensureScheduled(getApplication())
            PresenceMonitor.runCheck(getApplication())
        }
    }

    fun toggleBleDevice(device: BleDevice, enabled: Boolean) {
        viewModelScope.launch {
            repository.updateBleDevice(
                device.copy(
                    isEnabled = enabled,
                    lastState = "UNKNOWN",
                    pendingSinceMillis = 0L,
                )
            )
            PresenceMonitor.ensureScheduled(getApplication())
            if (enabled) PresenceMonitor.runCheck(getApplication())
        }
    }

    fun deleteBleDevice(device: BleDevice) {
        viewModelScope.launch {
            repository.deleteBleDevice(device)
            PresenceMonitor.ensureScheduled(getApplication())
        }
    }

    fun saveHomeWifi(ssid: String) {
        viewModelScope.launch {
            val current = repository.getHomeWifi() ?: HomeWifi()
            repository.saveHomeWifi(
                current.copy(ssid = ssid.trim(), isEnabled = true)
            )
            PresenceMonitor.resetWifiBaseline(getApplication())
            PresenceMonitor.ensureScheduled(getApplication())
            refreshWifi()
        }
    }

    fun updateHomeWifi(transform: (HomeWifi) -> HomeWifi) {
        viewModelScope.launch {
            val current = repository.getHomeWifi() ?: HomeWifi()
            repository.saveHomeWifi(transform(current))
            PresenceMonitor.ensureScheduled(getApplication())
        }
    }

    fun sweepNow() {
        if (_isSweeping.value) return
        _isSweeping.value = true
        viewModelScope.launch {
            runCatching {
                PresenceMonitor.runCheck(getApplication(), manualSweep = true)
            }
            _isSweeping.value = false
            refreshWifi()
        }
    }

    fun setNetworkDeviceStatus(device: NetworkDevice, status: NetworkDeviceStatus) {
        viewModelScope.launch {
            repository.updateNetworkDevice(device.copy(status = status.name))
        }
    }

    fun renameNetworkDevice(device: NetworkDevice, name: String) {
        viewModelScope.launch {
            repository.updateNetworkDevice(
                device.copy(
                    name = name.trim(),
                    status = if (name.isNotBlank() &&
                        device.status == NetworkDeviceStatus.ESTRANHO.name
                    ) {
                        NetworkDeviceStatus.CONHECIDO.name
                    } else {
                        device.status
                    },
                )
            )
        }
    }
}
