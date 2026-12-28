package com.socrateslever.alarmeaqui.data

import com.socrateslever.alarmeaqui.trip.DangerZone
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

    suspend fun activeDangerZones(): List<DangerZone> =
        dangerDao.getActiveDangers().map { it.toDangerZone() }

    suspend fun saveDanger(danger: DangerPoint) = dangerDao.insertDanger(danger)

    suspend fun updateDanger(danger: DangerPoint) = dangerDao.updateDanger(danger)

    suspend fun deleteDanger(danger: DangerPoint) = dangerDao.deleteDanger(danger)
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
