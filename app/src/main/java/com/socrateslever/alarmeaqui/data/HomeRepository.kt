package com.socrateslever.alarmeaqui.data

import com.socrateslever.alarmeaqui.home.TuyaDevice
import com.socrateslever.alarmeaqui.home.nextOnSinceMillis
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class HomeRepository @Inject constructor(
    private val homeDao: HomeDao,
) {
    val devices: Flow<List<HomeDevice>> = homeDao.observeDevices()
    val rules: Flow<List<HomeRule>> = homeDao.observeRules()
    val history: Flow<List<HomeHistoryEntry>> = homeDao.observeHistory()

    suspend fun devicesOnce(): List<HomeDevice> = homeDao.getDevices()
    suspend fun getDevice(id: String): HomeDevice? = homeDao.getDevice(id)
    suspend fun updateDevice(device: HomeDevice) = homeDao.updateDevice(device)

    /**
     * Guarda a lista vinda da Tuya (ou da simulação) preservando o
     * "ligado desde" de quem já era conhecido. Aparelho que sumiu da
     * conta sai da lista; regras dele ficam, mas param de agir.
     */
    suspend fun saveDevices(devices: List<TuyaDevice>, simulated: Boolean) {
        val existing = homeDao.getDevices().associateBy { it.id }
        val now = System.currentTimeMillis()
        val merged = devices.map { device ->
            val previous = existing[device.id]
            val previousIsOn = when (previous?.isOn) {
                1 -> true
                0 -> false
                else -> null
            }
            HomeDevice(
                id = device.id,
                name = device.name,
                category = device.category,
                online = device.online,
                switchCode = device.switchCode.orEmpty(),
                isOn = when (device.isOn) {
                    true -> 1
                    false -> 0
                    null -> previous?.isOn ?: -1
                },
                onSinceMillis = nextOnSinceMillis(
                    previousIsOn = previousIsOn,
                    previousOnSinceMillis = previous?.onSinceMillis ?: 0L,
                    newIsOn = device.isOn ?: previousIsOn,
                    nowMillis = now,
                ),
                lastAlertedOnSinceMillis = previous?.lastAlertedOnSinceMillis ?: 0L,
                simulated = simulated,
                lastCheckedAtMillis = now,
            )
        }
        homeDao.deleteDevicesBySimulated(simulated)
        homeDao.insertDevices(merged)
    }

    suspend fun clearSimulatedDevices() = homeDao.deleteDevicesBySimulated(true)

    suspend fun enabledRealRules(): List<HomeRule> = homeDao.getEnabledRealRules()
    suspend fun getRule(id: String): HomeRule? = homeDao.getRule(id)
    suspend fun saveRule(rule: HomeRule) = homeDao.insertRule(rule)
    suspend fun updateRule(rule: HomeRule) = homeDao.updateRule(rule)
    suspend fun deleteRule(rule: HomeRule) = homeDao.deleteRule(rule)

    suspend fun addHistory(title: String) {
        homeDao.insertHistory(HomeHistoryEntry(title = title))
        homeDao.pruneHistory()
    }
}

fun HomeDevice.toTuyaDevice(): TuyaDevice = TuyaDevice(
    id = id,
    name = name,
    category = category,
    online = online,
    switchCode = switchCode.takeIf { it.isNotBlank() },
    isOn = when (isOn) {
        1 -> true
        0 -> false
        else -> null
    },
    simulated = simulated,
)
