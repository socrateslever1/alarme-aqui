package com.socrateslever.alarmeaqui.data

import com.socrateslever.alarmeaqui.trip.DangerCategory
import com.socrateslever.alarmeaqui.trip.DangerZone
import com.socrateslever.alarmeaqui.trip.SharedDangerLogic
import com.socrateslever.alarmeaqui.trip.TripStop
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

fun ItineraryStop.toTripStop(): TripStop =
    TripStop(id, name, latitude, longitude, radiusMeters)

fun DangerPoint.toDangerZone(): DangerZone =
    DangerZone(id, name, note, latitude, longitude, radiusMeters, isActive)

@Singleton
class TripRepository @Inject constructor(
    private val itineraryDao: ItineraryDao,
    private val dangerDao: DangerDao,
    private val sharedClient: SharedDangerClient,
) {
    val itineraries: Flow<List<Itinerary>> = itineraryDao.observeItineraries()
    val allStops: Flow<List<ItineraryStop>> = itineraryDao.observeAllStops()
    val activeItinerary: Flow<Itinerary?> = itineraryDao.observeActiveItinerary()
    val dangers: Flow<List<DangerPoint>> = dangerDao.observeDangers()

    suspend fun stopsOf(itineraryId: String): List<ItineraryStop> =
        itineraryDao.getStops(itineraryId)

    fun observeStops(itineraryId: String): Flow<List<ItineraryStop>> =
        itineraryDao.observeStops(itineraryId)

    suspend fun getItinerary(id: String): Itinerary? = itineraryDao.getItinerary(id)

    suspend fun getActiveItinerary(): Itinerary? = itineraryDao.getActiveItinerary()

    suspend fun activeStops(): List<TripStop> {
        val active = itineraryDao.getActiveItinerary() ?: return emptyList()
        return itineraryDao.getStops(active.id).map { it.toTripStop() }
    }

    /** Salva o roteiro e suas paradas na ordem dada. */
    suspend fun saveItinerary(itinerary: Itinerary, stops: List<ItineraryStop>) {
        itineraryDao.insertItinerary(itinerary)
        itineraryDao.deleteStops(itinerary.id)
        itineraryDao.insertStops(
            stops.mapIndexed { index, stop ->
                stop.copy(itineraryId = itinerary.id, position = index)
            }
        )
    }

    suspend fun deleteItinerary(itinerary: Itinerary) {
        itineraryDao.deleteStops(itinerary.id)
        itineraryDao.deleteItinerary(itinerary)
    }

    /** Um roteiro ativo por vez, como o alarme simples. */
    suspend fun activateItinerary(id: String) {
        itineraryDao.deactivateAll()
        itineraryDao.getItinerary(id)?.let {
            itineraryDao.updateItinerary(
                it.copy(isActive = true, currentStopIndex = 0)
            )
        }
    }

    suspend fun setCurrentStopIndex(id: String, index: Int) {
        itineraryDao.getItinerary(id)?.let {
            itineraryDao.updateItinerary(it.copy(currentStopIndex = index))
        }
    }

    suspend fun deactivateItinerary(id: String) {
        itineraryDao.getItinerary(id)?.let {
            if (it.isActive) {
                itineraryDao.updateItinerary(
                    it.copy(isActive = false, currentStopIndex = 0)
                )
            }
        }
    }

    /**
     * Perigos que avisam na viagem: os meus ativos + os compartilhados
     * em cache ainda válidos, mesclados sem duplicar. Expirado ou
     * derrubado por reportes não avisa.
     */
    suspend fun activeDangerZones(now: Long = System.currentTimeMillis()): List<DangerZone> {
        val all = dangerDao.getActiveDangers().filter { danger ->
            !danger.shared || danger.isMine || SharedDangerLogic.isVisible(
                DangerCategory.fromName(danger.category),
                danger.lastConfirmedAt.takeIf { it > 0 } ?: danger.createdAt,
                danger.confirmations, danger.reports, now,
            )
        }
        val mine = all.filter { it.isMine }
        val shared = all.filter { !it.isMine }
        return SharedDangerLogic.mergeDangers(
            mine, shared,
            remoteIdOf = { it.remoteId },
            latitudeOf = { it.latitude },
            longitudeOf = { it.longitude },
            categoryOf = { it.category },
        ).map { it.toDangerZone() }
    }

    suspend fun saveDanger(danger: DangerPoint) {
        val prepared = prepareForSave(danger)
        dangerDao.insertDanger(prepared)
        if (prepared.pendingSync) pushPending()
    }

    suspend fun updateDanger(danger: DangerPoint) {
        val prepared = prepareForSave(danger)
        dangerDao.updateDanger(prepared)
        if (prepared.pendingSync) pushPending()
    }

    suspend fun deleteDanger(danger: DangerPoint) = dangerDao.deleteDanger(danger)

    /**
     * Nota pública limpa e fila: compartilhado sem id remoto fica
     * pendingSync até a base responder; só meu nunca sai do aparelho.
     */
    private fun prepareForSave(danger: DangerPoint): DangerPoint {
        if (!danger.shared) return danger.copy(pendingSync = false)
        val cleanNote = SharedDangerLogic.cleanNote(danger.note).orEmpty()
        return danger.copy(
            note = cleanNote,
            pendingSync = danger.remoteId == null,
            lastConfirmedAt = danger.lastConfirmedAt.takeIf { it > 0 }
                ?: danger.createdAt,
        )
    }

    /** Quantos compartilhados este aparelho já marcou hoje. */
    suspend fun sharedTodayCount(now: Long = System.currentTimeMillis()): Int {
        val startOfDay = now - (now % (24L * 60 * 60 * 1000))
        return dangerDao.countSharedSince(startOfDay)
    }

    val sharedBaseConfigured: Boolean get() = sharedClient.isConfigured
    val sharedBaseUrl: String get() = sharedClient.baseUrl
    val sharedLastSyncAt: Long get() = sharedClient.lastSyncAt

    fun saveSharedBaseConfig(url: String, anonKey: String) =
        sharedClient.saveConfig(url, anonKey)

    suspend fun testSharedBase(): Boolean = sharedClient.testConnection()

    /** Sobe a fila de compartilhados; sem base/internet, continua na fila. */
    suspend fun pushPending() {
        if (!sharedClient.isConfigured) return
        for (danger in dangerDao.getPendingSync()) {
            val remoteId = sharedClient.insert(danger) ?: continue
            dangerDao.updateDanger(
                danger.copy(remoteId = remoteId, pendingSync = false),
            )
        }
    }

    /**
     * Sincroniza ao redor de um ponto: sobe a fila, manda votos
     * pendentes e baixa os compartilhados da região para o cache
     * local. Busca limitada (caixa de ~60 km), nunca o país inteiro.
     * Devolve true se a base respondeu.
     */
    suspend fun syncSharedDangers(latitude: Double, longitude: Double): Boolean {
        if (!sharedClient.isConfigured) return false
        pushPending()
        for (vote in sharedClient.pendingVotes()) {
            val parts = vote.split("|")
            if (parts.size == 2 &&
                sharedClient.vote(parts[0], confirm = parts[1] == "confirm")
            ) {
                sharedClient.removePendingVote(vote)
            }
        }
        val remote = sharedClient.fetchNearby(latitude, longitude) ?: return false
        val now = System.currentTimeMillis()
        val visible = remote.filter {
            SharedDangerLogic.isVisible(
                DangerCategory.fromName(it.category),
                it.lastConfirmedAt.takeIf { t -> t > 0 } ?: it.createdAt,
                it.confirmations, it.reports, now,
            )
        }
        for (item in visible) {
            val existing = dangerDao.getByRemoteId(item.remoteId)
            if (existing != null && existing.isMine) {
                // O meu perigo voltando da base: atualiza contadores.
                dangerDao.updateDanger(
                    existing.copy(
                        confirmations = item.confirmations,
                        reports = item.reports,
                        lastConfirmedAt = item.lastConfirmedAt,
                    ),
                )
            } else {
                dangerDao.insertDanger(
                    DangerPoint(
                        id = existing?.id ?: "shared-${item.remoteId}",
                        name = item.name.ifBlank {
                            DangerCategory.fromName(item.category).labelPt
                        },
                        note = item.note,
                        latitude = item.latitude,
                        longitude = item.longitude,
                        radiusMeters = item.radiusMeters,
                        isActive = existing?.isActive ?: true,
                        createdAt = item.createdAt,
                        category = item.category,
                        shared = true,
                        remoteId = item.remoteId,
                        confirmations = item.confirmations,
                        reports = item.reports,
                        lastConfirmedAt = item.lastConfirmedAt,
                        isMine = false,
                        pendingSync = false,
                    ),
                )
            }
        }
        // Cache vencido ou derrubado por reportes sai do aparelho;
        // perigo de outra região fica para a sincronização perto dele.
        for (cached in dangerDao.getActiveDangers().filter { !it.isMine }) {
            val stillVisible = SharedDangerLogic.isVisible(
                DangerCategory.fromName(cached.category),
                cached.lastConfirmedAt.takeIf { it > 0 } ?: cached.createdAt,
                cached.confirmations, cached.reports, now,
            )
            if (!stillVisible) dangerDao.deleteDanger(cached)
        }
        sharedClient.lastSyncAt = now
        return true
    }

    /** Confirmar/reportar sem conta; offline vira voto pendente. */
    suspend fun voteDanger(danger: DangerPoint, confirm: Boolean) {
        val remoteId = danger.remoteId ?: return
        val updated = if (confirm) {
            danger.copy(
                confirmations = danger.confirmations + 1,
                lastConfirmedAt = System.currentTimeMillis(),
            )
        } else {
            danger.copy(reports = danger.reports + 1)
        }
        dangerDao.updateDanger(updated)
        val sent = sharedClient.vote(remoteId, confirm)
        if (!sent) {
            sharedClient.addPendingVote(
                "$remoteId|${if (confirm) "confirm" else "report"}",
            )
        }
    }
}

@Singleton
class TimeRepository @Inject constructor(
    private val timeDao: TimeDao,
) {
    val clockAlarms: Flow<List<ClockAlarm>> = timeDao.observeClockAlarms()
    val runningCountdowns: Flow<List<Countdown>> = timeDao.observeRunningCountdowns()
    val forgotItems: Flow<List<ForgotItem>> = timeDao.observeForgotItems()

    suspend fun getClockAlarm(id: String): ClockAlarm? = timeDao.getClockAlarm(id)
    suspend fun enabledClockAlarms(): List<ClockAlarm> = timeDao.getEnabledClockAlarms()
    suspend fun saveClockAlarm(alarm: ClockAlarm) = timeDao.insertClockAlarm(alarm)
    suspend fun updateClockAlarm(alarm: ClockAlarm) = timeDao.updateClockAlarm(alarm)
    suspend fun deleteClockAlarm(alarm: ClockAlarm) = timeDao.deleteClockAlarm(alarm)

    suspend fun getCountdown(id: String): Countdown? = timeDao.getCountdown(id)
    suspend fun runningCountdownsOnce(): List<Countdown> = timeDao.getRunningCountdowns()
    suspend fun saveCountdown(countdown: Countdown) = timeDao.insertCountdown(countdown)
    suspend fun updateCountdown(countdown: Countdown) = timeDao.updateCountdown(countdown)
    suspend fun deleteCountdown(countdown: Countdown) = timeDao.deleteCountdown(countdown)

    suspend fun getForgotItem(id: String): ForgotItem? = timeDao.getForgotItem(id)
    suspend fun onForgotItems(): List<ForgotItem> = timeDao.getOnForgotItems()
    suspend fun saveForgotItem(item: ForgotItem) = timeDao.insertForgotItem(item)
    suspend fun updateForgotItem(item: ForgotItem) = timeDao.updateForgotItem(item)
    suspend fun deleteForgotItem(item: ForgotItem) = timeDao.deleteForgotItem(item)
}
