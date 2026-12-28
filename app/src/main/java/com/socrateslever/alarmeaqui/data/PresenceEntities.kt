package com.socrateslever.alarmeaqui.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/**
 * Tabelas da Presença (1.7.0): aparelhos Bluetooth vigiados, Wi-Fi de
 * casa, aparelhos vistos na rede local e histórico de avisos. Tudo
 * local no Room, sem servidor e sem custo de API.
 */

enum class PresenceAlertMode { NOTIFICACAO, ALARME }

@Entity(tableName = "ble_devices")
data class BleDevice(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** Endereço Bluetooth visto na busca. */
    val address: String,
    /** Nome anunciado pelo aparelho, quando ele anuncia algum. */
    val advertisedName: String = "",
    val enterRssi: Int = -72,
    val exitRssi: Int = -87,
    val alertMode: String = PresenceAlertMode.NOTIFICACAO.name,
    val alertOnArrive: Boolean = true,
    val alertOnLeave: Boolean = true,
    val isEnabled: Boolean = true,
    /** PresenceState.name: UNKNOWN, NEAR ou AWAY. */
    val lastState: String = "UNKNOWN",
    /** Início da transição em andamento; 0 = nenhuma. */
    val pendingSinceMillis: Long = 0L,
    val lastSeenAtMillis: Long = 0L,
    val lastRssi: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Linha única (id = 1): a rede de casa e o que vigiar nela. */
@Entity(tableName = "home_wifi")
data class HomeWifi(
    @PrimaryKey val id: Int = 1,
    val ssid: String = "",
    val isEnabled: Boolean = false,
    val alertOnArrive: Boolean = true,
    val alertOnLeave: Boolean = true,
    /** Avisar aparelho desconhecido novo na rede local. */
    val watchStrangers: Boolean = false,
    /** Última varredura da rede local; 0 = nunca (próxima vira base). */
    val lastSweepAtMillis: Long = 0L,
)

@Entity(tableName = "network_devices")
data class NetworkDevice(
    /** networkDeviceKey(): nome anunciado ou IP. */
    @PrimaryKey val key: String,
    /** Nome dado pela pessoa; vazio = usa hostname/IP. */
    val name: String = "",
    val hostname: String = "",
    val lastIp: String = "",
    /** NetworkDeviceStatus.name: CONHECIDO, IGNORADO ou ESTRANHO. */
    val status: String = "ESTRANHO",
    val firstSeenAtMillis: Long = System.currentTimeMillis(),
    val lastSeenAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "presence_history")
data class PresenceHistoryEntry(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    /** BLE_CHEGOU, BLE_SAIU, WIFI_CHEGOU, WIFI_SAIU, REDE_ESTRANHO. */
    val kind: String,
    val title: String,
    val atMillis: Long = System.currentTimeMillis(),
)

@Dao
interface PresenceDao {
    @Query("SELECT * FROM ble_devices ORDER BY createdAt ASC")
    fun observeBleDevices(): Flow<List<BleDevice>>

    @Query("SELECT * FROM ble_devices WHERE isEnabled = 1")
    suspend fun getEnabledBleDevices(): List<BleDevice>

    @Query("SELECT * FROM ble_devices WHERE id = :id")
    suspend fun getBleDevice(id: String): BleDevice?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBleDevice(device: BleDevice)

    @Update
    suspend fun updateBleDevice(device: BleDevice)

    @Delete
    suspend fun deleteBleDevice(device: BleDevice)

    @Query("SELECT * FROM home_wifi WHERE id = 1")
    fun observeHomeWifi(): Flow<HomeWifi?>

    @Query("SELECT * FROM home_wifi WHERE id = 1")
    suspend fun getHomeWifi(): HomeWifi?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHomeWifi(homeWifi: HomeWifi)

    @Query("SELECT * FROM network_devices ORDER BY lastSeenAtMillis DESC")
    fun observeNetworkDevices(): Flow<List<NetworkDevice>>

    @Query("SELECT * FROM network_devices")
    suspend fun getNetworkDevices(): List<NetworkDevice>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNetworkDevices(devices: List<NetworkDevice>)

    @Update
    suspend fun updateNetworkDevice(device: NetworkDevice)

    @Delete
    suspend fun deleteNetworkDevice(device: NetworkDevice)

    @Query("SELECT * FROM presence_history ORDER BY atMillis DESC LIMIT 30")
    fun observeHistory(): Flow<List<PresenceHistoryEntry>>

    @Insert
    suspend fun insertHistory(entry: PresenceHistoryEntry)

    @Query(
        "DELETE FROM presence_history WHERE id NOT IN " +
            "(SELECT id FROM presence_history ORDER BY atMillis DESC LIMIT 100)"
    )
    suspend fun pruneHistory()
}
