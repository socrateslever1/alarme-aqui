package com.socrateslever.alarmeaqui.trip

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Uma parada do roteiro, já na ordem da viagem. */
data class TripStop(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double,
)

/** Ponto de perigo marcado pelo usuário; tudo local, sem servidor. */
data class DangerZone(
    val id: String,
    val name: String,
    val note: String = "",
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double,
    val isActive: Boolean = true,
)

fun haversineMeters(
    lat1: Double,
    lng1: Double,
    lat2: Double,
    lng2: Double,
): Double {
    val earth = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
        sin(dLng / 2) * sin(dLng / 2)
    return 2 * earth * asin(sqrt(a))
}

/**
 * Avanço do roteiro: chegar numa parada intermediária toca e já aponta
 * para a próxima; só a última parada é a chegada final (comportamento
 * idêntico ao alarme simples de um destino).
 */
object ItineraryLogic {

    sealed interface ArrivalOutcome {
        /** Chegou numa parada intermediária: tocar e seguir para [nextIndex]. */
        data class AdvanceTo(val nextIndex: Int) : ArrivalOutcome

        /** Chegou no destino final: toque de chegada comum. */
        data object FinalArrival : ArrivalOutcome

        /** Ainda não chegou (fora do raio da parada atual). */
        data object NotYet : ArrivalOutcome
    }

    fun onPosition(
        stops: List<TripStop>,
        currentIndex: Int,
        latitude: Double,
        longitude: Double,
    ): ArrivalOutcome {
        val stop = stops.getOrNull(currentIndex) ?: return ArrivalOutcome.NotYet
        val distance = haversineMeters(latitude, longitude, stop.latitude, stop.longitude)
        if (distance > stop.radiusMeters) return ArrivalOutcome.NotYet
        return if (currentIndex >= stops.lastIndex) {
            ArrivalOutcome.FinalArrival
        } else {
            ArrivalOutcome.AdvanceTo(currentIndex + 1)
        }
    }

    /** Pular a parada atual; null quando já é a última (aí é cancelar). */
    fun skipTarget(stops: List<TripStop>, currentIndex: Int): Int? =
        if (currentIndex < stops.lastIndex) currentIndex + 1 else null

    /** Paradas que ainda faltam depois da atual, na ordem. */
    fun upcomingStops(stops: List<TripStop>, currentIndex: Int): List<TripStop> =
        stops.drop(currentIndex + 1)

    /** Reordenar movendo o item de [from] para [to], sem perder ninguém. */
    fun <T> move(items: List<T>, from: Int, to: Int): List<T> {
        if (from !in items.indices || to !in items.indices || from == to) return items
        val result = items.toMutableList()
        val item = result.removeAt(from)
        result.add(to, item)
        return result
    }

    /**
     * Distância em linha reta somando as paradas que faltam, a partir da
     * posição atual. Serve de reserva quando a rota pela estrada ainda
     * não chegou; com rota, quem manda é o OSRM.
     */
    fun remainingStraightMeters(
        stops: List<TripStop>,
        currentIndex: Int,
        latitude: Double,
        longitude: Double,
    ): Double {
        if (currentIndex !in stops.indices) return 0.0
        var total = 0.0
        var fromLat = latitude
        var fromLng = longitude
        for (index in currentIndex..stops.lastIndex) {
            val stop = stops[index]
            total += haversineMeters(fromLat, fromLng, stop.latitude, stop.longitude)
            fromLat = stop.latitude
            fromLng = stop.longitude
        }
        return total
    }
}

/**
 * Disparo do aviso de perigo com histerese: avisa ao entrar no raio,
 * não repete enquanto estiver dentro (ou silenciado), e só rearma
 * depois de sair bem para fora do raio. Silenciar vale só para aquela
 * aproximação — o ponto continua ativo para a próxima viagem.
 */
class DangerMonitor(
    private val rearmFactor: Double = 1.5,
    private val rearmExtraMeters: Double = 500.0,
) {
    enum class ZoneState { OUTSIDE, ALERTING, SILENCED, INSIDE_QUIET }

    private val states = mutableMapOf<String, ZoneState>()

    data class Alert(val zone: DangerZone, val distanceMeters: Double)

    fun stateOf(zoneId: String): ZoneState = states[zoneId] ?: ZoneState.OUTSIDE

    /**
     * Avalia a posição contra os perigos ativos. Devolve os avisos novos
     * (entrada no raio) desta posição; quem já estava dentro não repete.
     */
    fun evaluate(
        zones: List<DangerZone>,
        latitude: Double,
        longitude: Double,
    ): List<Alert> {
        val alerts = mutableListOf<Alert>()
        val knownIds = zones.map { it.id }.toSet()
        states.keys.retainAll(knownIds)
        for (zone in zones) {
            if (!zone.isActive) {
                states[zone.id] = ZoneState.OUTSIDE
                continue
            }
            val distance = haversineMeters(
                latitude, longitude, zone.latitude, zone.longitude,
            )
            val state = stateOf(zone.id)
            val rearmDistance = zone.radiusMeters * rearmFactor + rearmExtraMeters
            when {
                distance <= zone.radiusMeters -> {
                    if (state == ZoneState.OUTSIDE) {
                        states[zone.id] = ZoneState.ALERTING
                        alerts += Alert(zone, distance)
                    }
                }
                distance > rearmDistance -> states[zone.id] = ZoneState.OUTSIDE
                // Entre o raio e a distância de rearme: mantém o estado
                // (histerese) para o aviso não piscar na borda.
                state == ZoneState.ALERTING -> states[zone.id] = ZoneState.INSIDE_QUIET
            }
        }
        return alerts
    }

    /** Silencia o aviso atual sem apagar nem desativar o ponto. */
    fun silence(zoneId: String) {
        if (stateOf(zoneId) == ZoneState.ALERTING ||
            stateOf(zoneId) == ZoneState.INSIDE_QUIET
        ) {
            states[zoneId] = ZoneState.SILENCED
        }
    }

    fun isAlerting(zoneId: String): Boolean = stateOf(zoneId) == ZoneState.ALERTING

    fun reset() = states.clear()
}
