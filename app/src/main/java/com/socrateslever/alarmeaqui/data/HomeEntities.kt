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
 * Tabelas da Casa/Tuya (1.8.0): aparelhos conhecidos, regras e
 * histórico. As credenciais NÃO ficam aqui — ficam cifradas no
 * Keystore (TuyaCredentialStore). Tudo local.
 */

/** Aparelho Tuya conhecido, com o último estado lido. */
@Entity(tableName = "home_devices")
data class HomeDevice(
    @PrimaryKey val id: String,
    val name: String,
    val category: String = "",
    val online: Boolean = false,
    /** Código liga/desliga; vazio = somente leitura. */
    val switchCode: String = "",
    /** -1 desconhecido, 0 desligado, 1 ligado. */
    val isOn: Int = -1,
    /** Desde quando está ligado (primeira leitura ligada); 0 = não. */
    val onSinceMillis: Long = 0L,
    /** Período ligado já alertado, para não repetir o aviso. */
    val lastAlertedOnSinceMillis: Long = 0L,
    val simulated: Boolean = false,
    val lastCheckedAtMillis: Long = 0L,
)

@Entity(tableName = "home_rules")
data class HomeRule(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val deviceId: String,
    val deviceName: String,
    val switchCode: String = "",
    /** HomeRuleKind.name: TEMPO_LIGADO, AO_CHEGAR ou AO_SAIR. */
    val kind: String,
    /** TEMPO_LIGADO: limite em minutos. */
    val limitMinutes: Int = 60,
    /** AO_CHEGAR/AO_SAIR: true liga, false desliga. */
    val turnOn: Boolean = true,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val radiusMeters: Double = 200.0,
    /** HomeAlertMode.name, para o aviso de tempo ligado. */
    val alertMode: String = "NOTIFICACAO_FORTE",
    val isEnabled: Boolean = true,
    val simulated: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "home_history")
data class HomeHistoryEntry(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val atMillis: Long = System.currentTimeMillis(),
)

@Dao
interface HomeDao {
    @Query("SELECT * FROM home_devices ORDER BY simulated ASC, name ASC")
    fun observeDevices(): Flow<List<HomeDevice>>

    @Query("SELECT * FROM home_devices")
    suspend fun getDevices(): List<HomeDevice>

    @Query("SELECT * FROM home_devices WHERE id = :id")
    suspend fun getDevice(id: String): HomeDevice?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDevices(devices: List<HomeDevice>)

    @Update
    suspend fun updateDevice(device: HomeDevice)

    @Query("DELETE FROM home_devices WHERE simulated = :simulated")
    suspend fun deleteDevicesBySimulated(simulated: Boolean)

    @Query("SELECT * FROM home_rules ORDER BY createdAt ASC")
    fun observeRules(): Flow<List<HomeRule>>

    @Query("SELECT * FROM home_rules WHERE isEnabled = 1 AND simulated = 0")
    suspend fun getEnabledRealRules(): List<HomeRule>

    @Query("SELECT * FROM home_rules WHERE id = :id")
    suspend fun getRule(id: String): HomeRule?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRule(rule: HomeRule)

    @Update
    suspend fun updateRule(rule: HomeRule)

    @Delete
    suspend fun deleteRule(rule: HomeRule)

    @Query("SELECT * FROM home_history ORDER BY atMillis DESC LIMIT 30")
    fun observeHistory(): Flow<List<HomeHistoryEntry>>

    @Insert
    suspend fun insertHistory(entry: HomeHistoryEntry)

    @Query(
        "DELETE FROM home_history WHERE id NOT IN " +
            "(SELECT id FROM home_history ORDER BY atMillis DESC LIMIT 100)"
    )
    suspend fun pruneHistory()
}
