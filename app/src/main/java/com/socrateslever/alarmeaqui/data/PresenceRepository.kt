package com.socrateslever.alarmeaqui.data

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class PresenceRepository @Inject constructor(
    private val presenceDao: PresenceDao,
) {
    val bleDevices: Flow<List<BleDevice>> = presenceDao.observeBleDevices()
    val homeWifi: Flow<HomeWifi?> = presenceDao.observeHomeWifi()
    val networkDevices: Flow<List<NetworkDevice>> = presenceDao.observeNetworkDevices()
    val history: Flow<List<PresenceHistoryEntry>> = presenceDao.observeHistory()

    suspend fun enabledBleDevices(): List<BleDevice> = presenceDao.getEnabledBleDevices()
    suspend fun getBleDevice(id: String): BleDevice? = presenceDao.getBleDevice(id)
    suspend fun saveBleDevice(device: BleDevice) = presenceDao.insertBleDevice(device)
    suspend fun updateBleDevice(device: BleDevice) = presenceDao.updateBleDevice(device)
    suspend fun deleteBleDevice(device: BleDevice) = presenceDao.deleteBleDevice(device)

    suspend fun getHomeWifi(): HomeWifi? = presenceDao.getHomeWifi()
    suspend fun saveHomeWifi(homeWifi: HomeWifi) = presenceDao.insertHomeWifi(homeWifi)

    suspend fun networkDevicesOnce(): List<NetworkDevice> = presenceDao.getNetworkDevices()
    suspend fun saveNetworkDevices(devices: List<NetworkDevice>) =
        presenceDao.insertNetworkDevices(devices)

    suspend fun updateNetworkDevice(device: NetworkDevice) =
        presenceDao.updateNetworkDevice(device)

    suspend fun deleteNetworkDevice(device: NetworkDevice) =
        presenceDao.deleteNetworkDevice(device)

    suspend fun addHistory(kind: String, title: String) {
        presenceDao.insertHistory(PresenceHistoryEntry(kind = kind, title = title))
        presenceDao.pruneHistory()
    }
}
