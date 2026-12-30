package com.socrateslever.alarmeaqui.data

import androidx.room.ColumnInfo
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
 * Tabelas da expansão 1.6.0 (roteiro com paradas, perigos, alarme de
 * horário, temporizadores e "esqueci ligado"). Tudo local no Room,
 * sem servidor e sem custo de API.
 */

@Entity(tableName = "itineraries")
data class Itinerary(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val isActive: Boolean = false,
    val currentStopIndex: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "itinerary_stops")
data class ItineraryStop(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val itineraryId: String,
    val position: Int,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double = 500.0,
)

@Entity(tableName = "danger_points")
data class DangerPoint(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val note: String = "",
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double = 1_000.0,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    /** Categoria (DangerCategory.name); padrão dos perigos antigos. */
    @ColumnInfo(defaultValue = "'OUTRO'") val category: String = "OUTRO",
    /** true = visível para quem usa o app (base compartilhada). */
    @ColumnInfo(defaultValue = "0") val shared: Boolean = false,
    /** Id na base compartilhada; null = ainda não subiu ou é só meu. */
    val remoteId: String? = null,
    @ColumnInfo(defaultValue = "0") val confirmations: Int = 0,
    @ColumnInfo(defaultValue = "0") val reports: Int = 0,
    @ColumnInfo(defaultValue = "0") val lastConfirmedAt: Long = 0L,
    /** true = marcado neste aparelho; false = cópia de outro usuário. */
    @ColumnInfo(defaultValue = "1") val isMine: Boolean = true,
    /** Compartilhado aguardando internet/base para subir. */
    @ColumnInfo(defaultValue = "0") val pendingSync: Boolean = false,
)

@Entity(tableName = "clock_alarms")
data class ClockAlarm(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val hour: Int,
    val minute: Int,
    /** Bit (dia - 1), 1 = domingo … 7 = sábado. 0 = uma vez só. */
    val daysMask: Int = 0,
    val isEnabled: Boolean = true,
    val snoozeMinutes: Int = 10,
)

enum class CountdownKind { COZINHA, ESQUECI }

@Entity(tableName = "countdowns")
data class Countdown(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: String = CountdownKind.COZINHA.name,
    val durationSeconds: Long,
    val endsAtMillis: Long,
    val isRunning: Boolean = true,
    /** Item do "esqueci ligado" dono deste temporizador, se houver. */
    val forgotItemId: String? = null,
)

@Entity(tableName = "forgot_items")
data class ForgotItem(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val homeLatitude: Double,
    val homeLongitude: Double,
    val exitRadiusMeters: Double = 200.0,
    val isOn: Boolean = false,
    /** Temporizador nomeado ao ligar; 0 = sem temporizador. */
    val timerMinutes: Int = 0,
    val armedAtMillis: Long = 0L,
)

@Dao
interface ItineraryDao {
    @Query("SELECT * FROM itineraries ORDER BY createdAt DESC")
    fun observeItineraries(): Flow<List<Itinerary>>

    @Query("SELECT * FROM itineraries WHERE id = :id")
    suspend fun getItinerary(id: String): Itinerary?

    @Query("SELECT * FROM itineraries WHERE isActive = 1 LIMIT 1")
    fun observeActiveItinerary(): Flow<Itinerary?>

    @Query("SELECT * FROM itineraries WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveItinerary(): Itinerary?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItinerary(itinerary: Itinerary)

    @Update
    suspend fun updateItinerary(itinerary: Itinerary)

    @Delete
    suspend fun deleteItinerary(itinerary: Itinerary)

    @Query("UPDATE itineraries SET isActive = 0")
    suspend fun deactivateAll()

    @Query("SELECT * FROM itinerary_stops WHERE itineraryId = :itineraryId ORDER BY position ASC")
    fun observeStops(itineraryId: String): Flow<List<ItineraryStop>>

    @Query("SELECT * FROM itinerary_stops WHERE itineraryId = :itineraryId ORDER BY position ASC")
    suspend fun getStops(itineraryId: String): List<ItineraryStop>

    @Query("SELECT * FROM itinerary_stops ORDER BY itineraryId, position ASC")
    fun observeAllStops(): Flow<List<ItineraryStop>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStops(stops: List<ItineraryStop>)

    @Query("DELETE FROM itinerary_stops WHERE itineraryId = :itineraryId")
    suspend fun deleteStops(itineraryId: String)
}

@Dao
interface DangerDao {
    @Query("SELECT * FROM danger_points ORDER BY createdAt DESC")
    fun observeDangers(): Flow<List<DangerPoint>>

    @Query("SELECT * FROM danger_points WHERE isActive = 1")
    suspend fun getActiveDangers(): List<DangerPoint>

    @Query("SELECT * FROM danger_points WHERE id = :id")
    suspend fun getDanger(id: String): DangerPoint?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDanger(danger: DangerPoint)

    @Update
    suspend fun updateDanger(danger: DangerPoint)

    @Delete
    suspend fun deleteDanger(danger: DangerPoint)

    @Query("SELECT * FROM danger_points WHERE pendingSync = 1 AND isMine = 1")
    suspend fun getPendingSync(): List<DangerPoint>

    @Query("SELECT * FROM danger_points WHERE remoteId = :remoteId LIMIT 1")
    suspend fun getByRemoteId(remoteId: String): DangerPoint?

    @Query(
        "SELECT COUNT(*) FROM danger_points WHERE isMine = 1 AND shared = 1 " +
            "AND createdAt >= :sinceMillis"
    )
    suspend fun countSharedSince(sinceMillis: Long): Int

}

@Dao
interface TimeDao {
    @Query("SELECT * FROM clock_alarms ORDER BY hour, minute")
    fun observeClockAlarms(): Flow<List<ClockAlarm>>

    @Query("SELECT * FROM clock_alarms WHERE id = :id")
    suspend fun getClockAlarm(id: String): ClockAlarm?

    @Query("SELECT * FROM clock_alarms WHERE isEnabled = 1")
    suspend fun getEnabledClockAlarms(): List<ClockAlarm>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClockAlarm(alarm: ClockAlarm)

    @Update
    suspend fun updateClockAlarm(alarm: ClockAlarm)

    @Delete
    suspend fun deleteClockAlarm(alarm: ClockAlarm)

    @Query("SELECT * FROM countdowns WHERE isRunning = 1 ORDER BY endsAtMillis ASC")
    fun observeRunningCountdowns(): Flow<List<Countdown>>

    @Query("SELECT * FROM countdowns WHERE id = :id")
    suspend fun getCountdown(id: String): Countdown?

    @Query("SELECT * FROM countdowns WHERE isRunning = 1")
    suspend fun getRunningCountdowns(): List<Countdown>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCountdown(countdown: Countdown)

    @Update
    suspend fun updateCountdown(countdown: Countdown)

    @Delete
    suspend fun deleteCountdown(countdown: Countdown)

    @Query("SELECT * FROM forgot_items ORDER BY name ASC")
    fun observeForgotItems(): Flow<List<ForgotItem>>

    @Query("SELECT * FROM forgot_items WHERE id = :id")
    suspend fun getForgotItem(id: String): ForgotItem?

    @Query("SELECT * FROM forgot_items WHERE isOn = 1")
    suspend fun getOnForgotItems(): List<ForgotItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertForgotItem(item: ForgotItem)

    @Update
    suspend fun updateForgotItem(item: ForgotItem)

    @Delete
    suspend fun deleteForgotItem(item: ForgotItem)
}
