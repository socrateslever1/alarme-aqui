package com.socrateslever.alarmeaqui.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.HomeDevice
import com.socrateslever.alarmeaqui.data.HomeHistoryEntry
import com.socrateslever.alarmeaqui.data.HomeRepository
import com.socrateslever.alarmeaqui.data.HomeRule
import com.socrateslever.alarmeaqui.data.toTuyaDevice
import com.socrateslever.alarmeaqui.home.HomeGeofenceManager
import com.socrateslever.alarmeaqui.home.HomeMonitor
import com.socrateslever.alarmeaqui.home.LocalDiscovery
import com.socrateslever.alarmeaqui.home.NearbyHomeDevice
import com.socrateslever.alarmeaqui.home.simulatedNearbyDevices
import com.socrateslever.alarmeaqui.home.TuyaClient
import com.socrateslever.alarmeaqui.home.TuyaCredentialStore
import com.socrateslever.alarmeaqui.home.TuyaCredentials
import com.socrateslever.alarmeaqui.home.TuyaErrorKind
import com.socrateslever.alarmeaqui.home.TuyaException
import com.socrateslever.alarmeaqui.home.TuyaRegion
import com.socrateslever.alarmeaqui.home.maskAccessId
import com.socrateslever.alarmeaqui.home.simulatedTuyaDevices
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class CasaConnection { DESCONECTADO, SIMULACAO, CONECTADO }

@HiltViewModel
class CasaViewModel @Inject constructor(
    application: Application,
    private val repository: HomeRepository,
) : AndroidViewModel(application) {

    private val credentialStore = TuyaCredentialStore(application)

    val devices: StateFlow<List<HomeDevice>> = repository.devices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val rules: StateFlow<List<HomeRule>> = repository.rules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val history: StateFlow<List<HomeHistoryEntry>> = repository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _connection = MutableStateFlow(
        if (credentialStore.hasCredentials()) {
            CasaConnection.CONECTADO
        } else {
            CasaConnection.DESCONECTADO
        },
    )
    val connection: StateFlow<CasaConnection> = _connection

    private val _maskedAccessId = MutableStateFlow(
        credentialStore.load()?.let { maskAccessId(it.accessId) }.orEmpty(),
    )
    val maskedAccessId: StateFlow<String> = _maskedAccessId

    private val _region = MutableStateFlow(
        credentialStore.load()?.region ?: TuyaRegion.AMERICA_OESTE,
    )
    val region: StateFlow<TuyaRegion> = _region

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    /** Aparelhos reconhecidos por perto na rede da casa (sem conta). */
    private val _nearby = MutableStateFlow<List<NearbyHomeDevice>?>(null)
    val nearby: StateFlow<List<NearbyHomeDevice>?> = _nearby

    private val _isSearchingNearby = MutableStateFlow(false)
    val isSearchingNearby: StateFlow<Boolean> = _isSearchingNearby

    fun searchNearby() {
        if (_isSearchingNearby.value) return
        if (_connection.value == CasaConnection.SIMULACAO) {
            _nearby.value = simulatedNearbyDevices()
            return
        }
        _isSearchingNearby.value = true
        viewModelScope.launch {
            _nearby.value = runCatching {
                LocalDiscovery.search(getApplication())
            }.getOrDefault(emptyList())
            _isSearchingNearby.value = false
        }
    }

    fun clearFeedback() {
        _message.value = null
        _error.value = null
    }

    private fun errorText(e: Throwable): String {
        val app = getApplication<Application>()
        val kind = (e as? TuyaException)?.kind ?: TuyaErrorKind.GENERICO
        return app.getString(
            when (kind) {
                TuyaErrorKind.SEM_INTERNET -> R.string.home_error_no_internet
                TuyaErrorKind.CREDENCIAL -> R.string.home_error_credentials
                TuyaErrorKind.REGIAO_OU_PROJETO -> R.string.home_error_region
                TuyaErrorKind.SEM_PERMISSAO -> R.string.home_error_permission
                TuyaErrorKind.APARELHO_OFFLINE -> R.string.home_error_offline
                TuyaErrorKind.APARELHO_NAO_ENCONTRADO -> R.string.home_error_not_found
                TuyaErrorKind.COMANDO_NAO_SUPORTADO -> R.string.home_error_unsupported
                TuyaErrorKind.GENERICO -> R.string.home_error_generic
            },
        )
    }

    /**
     * Testa as credenciais na Tuya e só guarda no aparelho se a
     * autenticação passar. Depois busca os aparelhos da conta.
     */
    fun connect(accessId: String, accessSecret: String, region: TuyaRegion) {
        if (_isBusy.value) return
        val app = getApplication<Application>()
        if (accessId.isBlank() || accessSecret.isBlank()) {
            _error.value = app.getString(R.string.home_error_fill_fields)
            return
        }
        val credentials = TuyaCredentials(accessId.trim(), accessSecret.trim(), region)
        _isBusy.value = true
        _error.value = null
        viewModelScope.launch {
            runCatching {
                val client = TuyaClient(credentials)
                client.authenticate()
                credentialStore.save(credentials)
                _maskedAccessId.value = maskAccessId(credentials.accessId)
                _region.value = region
                _connection.value = CasaConnection.CONECTADO
                refreshDevicesWith(client)
            }.onSuccess {
                _message.value = app.getString(R.string.home_connected_ok)
                syncBackground()
            }.onFailure { e ->
                // Autenticou mas a lista falhou: continua conectado e
                // mostra o erro (ex.: falta vincular a conta/ativar IoT Core).
                if (_connection.value == CasaConnection.CONECTADO) {
                    syncBackground()
                }
                _error.value = errorText(e)
            }
            _isBusy.value = false
        }
    }

    fun refreshDevices() {
        if (_isBusy.value) return
        val credentials = credentialStore.load() ?: return
        _isBusy.value = true
        _error.value = null
        viewModelScope.launch {
            runCatching { refreshDevicesWith(TuyaClient(credentials)) }
                .onFailure { _error.value = errorText(it) }
            _isBusy.value = false
        }
    }

    private suspend fun refreshDevicesWith(client: TuyaClient) {
        val listed = client.listDevices()
        // Estado de cada controlável online, para mostrar ligado/desligado.
        val withState = listed.map { device ->
            if (device.controllable && device.online && device.isOn == null) {
                runCatching { client.refreshDeviceState(device) }.getOrDefault(device)
            } else {
                device
            }
        }
        repository.saveDevices(withState, simulated = false)
    }

    /** Desconectar apaga as chaves do aparelho e para as vigias. */
    fun disconnect() {
        credentialStore.clear()
        _maskedAccessId.value = ""
        _connection.value = CasaConnection.DESCONECTADO
        viewModelScope.launch {
            repository.saveDevices(emptyList(), simulated = false)
            syncBackground()
        }
        _message.value = getApplication<Application>()
            .getString(R.string.home_disconnected_ok)
    }

    fun enterSimulation() {
        _connection.value = CasaConnection.SIMULACAO
        _error.value = null
        viewModelScope.launch {
            repository.saveDevices(simulatedTuyaDevices(), simulated = true)
        }
    }

    fun exitSimulation() {
        _nearby.value = null
        _connection.value = if (credentialStore.hasCredentials()) {
            CasaConnection.CONECTADO
        } else {
            CasaConnection.DESCONECTADO
        }
        viewModelScope.launch { repository.clearSimulatedDevices() }
    }

    fun toggleDevice(device: HomeDevice, on: Boolean) {
        if (device.simulated) {
            viewModelScope.launch {
                repository.updateDevice(
                    device.copy(
                        isOn = if (on) 1 else 0,
                        onSinceMillis = if (on) System.currentTimeMillis() else 0L,
                        lastCheckedAtMillis = System.currentTimeMillis(),
                    ),
                )
            }
            return
        }
        val credentials = credentialStore.load() ?: return
        _error.value = null
        viewModelScope.launch {
            runCatching {
                TuyaClient(credentials).setDeviceOn(device.toTuyaDevice(), on)
            }.onSuccess {
                repository.updateDevice(
                    device.copy(
                        isOn = if (on) 1 else 0,
                        onSinceMillis = if (on) System.currentTimeMillis() else 0L,
                        lastCheckedAtMillis = System.currentTimeMillis(),
                    ),
                )
                repository.addHistory(
                    getApplication<Application>().getString(
                        if (on) R.string.home_rule_turned_on else R.string.home_rule_turned_off,
                        device.name,
                    ),
                )
            }.onFailure { _error.value = errorText(it) }
        }
    }

    fun saveRule(rule: HomeRule) {
        viewModelScope.launch {
            repository.saveRule(rule)
            syncBackground()
        }
    }

    fun toggleRule(rule: HomeRule, enabled: Boolean) {
        viewModelScope.launch {
            repository.updateRule(rule.copy(isEnabled = enabled))
            syncBackground()
        }
    }

    fun deleteRule(rule: HomeRule) {
        viewModelScope.launch {
            repository.deleteRule(rule)
            syncBackground()
        }
    }

    private fun syncBackground() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            runCatching { HomeMonitor.ensureScheduled(app) }
            runCatching { HomeGeofenceManager(app).syncAll() }
        }
    }
}
