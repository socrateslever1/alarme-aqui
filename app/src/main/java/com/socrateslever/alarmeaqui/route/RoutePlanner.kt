package com.socrateslever.alarmeaqui.route

import android.content.Context
import com.google.android.gms.maps.model.LatLng
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/** Rota pela estrada (OSRM público, sem chave e sem custo de API). */
data class RoadRoute(
    val points: List<LatLng>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val origin: LatLng,
    val destination: LatLng,
    val fetchedAtMillis: Long,
    /** Paradas do roteiro na ordem (vazio = destino simples). */
    val waypoints: List<LatLng> = emptyList(),
    /** Distância de cada perna (origem→parada1, parada1→parada2, …). */
    val legDistancesMeters: List<Double> = emptyList(),
    /** Duração de cada perna, na mesma ordem. */
    val legDurationsSeconds: List<Double> = emptyList(),
) {
    /**
     * Quanto falta até a parada de índice [stopIndex] e até o destino
     * final, descontando o que já foi andado desde a origem da rota.
     * Null quando a rota não tem pernas (destino simples).
     */
    fun remainingToStopMeters(stopIndex: Int, traveledMeters: Double): Double? {
        if (legDistancesMeters.isEmpty() || stopIndex !in legDistancesMeters.indices) {
            return null
        }
        val untilStop = legDistancesMeters.take(stopIndex + 1).sum()
        return (untilStop - traveledMeters).coerceAtLeast(0.0)
    }

    fun remainingDurationToStopSeconds(stopIndex: Int, traveledMeters: Double): Double? {
        if (legDurationsSeconds.isEmpty() || stopIndex !in legDurationsSeconds.indices) {
            return null
        }
        val totalDistance = legDistancesMeters.sum()
        if (totalDistance <= 0) return null
        val fractionLeft = ((totalDistance - traveledMeters) / totalDistance)
            .coerceIn(0.0, 1.0)
        val untilStop = legDurationsSeconds.take(stopIndex + 1).sum()
        // Proporção simples: o tempo que falta escala com a distância.
        val totalDuration = legDurationsSeconds.sum()
        val elapsedShare = 1.0 - fractionLeft
        return (untilStop - totalDuration * elapsedShare).coerceAtLeast(0.0)
    }
}

/**
 * Busca e guarda a rota localmente. Recalcula só quando faz sentido:
 * destino mudou, a posição andou 5 km desde a última rota ou o usuário
 * desviou mais de 1 km do traçado. Nunca a cada fix de GPS.
 */
object RoutePlanner {
    private const val PREFS = "route_cache"
    private const val KEY_ROUTE = "route_json"
    const val RECALC_AFTER_METERS = 5_000.0
    const val DEVIATION_METERS = 1_000.0

    @Volatile
    private var memoryCache: RoadRoute? = null

    fun cachedRoute(context: Context): RoadRoute? {
        memoryCache?.let { return it }
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ROUTE, null) ?: return null
        return runCatching { routeFromCache(raw) }.getOrNull()
            ?.also { memoryCache = it }
    }

    /** Rota em cache se ainda serve; senão busca no OSRM. Null = sem rota. */
    fun routeFor(context: Context, origin: LatLng, destination: LatLng): RoadRoute? =
        routeForStops(context, origin, listOf(destination))

    /**
     * Rota pela estrada passando por todas as paradas, na ordem.
     * Recálculo econômico: só a cada 5 km andados, desvio maior que
     * 1 km do traçado ou troca do roteiro (paradas diferentes).
     */
    fun routeForStops(
        context: Context,
        origin: LatLng,
        stops: List<LatLng>,
    ): RoadRoute? {
        if (stops.isEmpty()) return null
        val cached = cachedRoute(context)
        if (cached != null && !shouldRecalculate(cached, origin, stops)) {
            return cached
        }
        val fresh = fetchOsrmRoute(origin, stops) ?: return cached?.takeIf {
            sameStops(it.waypoints.ifEmpty { listOf(it.destination) }, stops)
        }
        memoryCache = fresh
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ROUTE, routeToCache(fresh))
                .apply()
        }
        return fresh
    }

    fun shouldRecalculate(route: RoadRoute, origin: LatLng, destination: LatLng): Boolean =
        shouldRecalculate(route, origin, listOf(destination))

    fun shouldRecalculate(route: RoadRoute, origin: LatLng, stops: List<LatLng>): Boolean {
        val routeStops = route.waypoints.ifEmpty { listOf(route.destination) }
        if (!sameStops(routeStops, stops)) return true
        if (distanceMeters(route.origin, origin) >= RECALC_AFTER_METERS) return true
        return distanceToRouteMeters(route.points, origin) > DEVIATION_METERS
    }

    private fun sameStops(a: List<LatLng>, b: List<LatLng>): Boolean =
        a.size == b.size && a.zip(b).all { (x, y) -> sameDestination(x, y) }

    private fun sameDestination(a: LatLng, b: LatLng): Boolean =
        abs(a.latitude - b.latitude) < 0.0005 && abs(a.longitude - b.longitude) < 0.0005

    fun distanceMeters(a: LatLng, b: LatLng): Double = haversineMeters(a, b)

    /** Distância aproximada até o traçado, amostrando os pontos da rota. */
    fun distanceToRouteMeters(points: List<LatLng>, position: LatLng): Double {
        if (points.isEmpty()) return Double.MAX_VALUE
        val step = maxOf(1, points.size / 200)
        var best = Double.MAX_VALUE
        var i = 0
        while (i < points.size) {
            val d = haversineMeters(points[i], position)
            if (d < best) best = d
            i += step
        }
        val last = haversineMeters(points.last(), position)
        return minOf(best, last)
    }

    fun haversineMeters(a: LatLng, b: LatLng): Double {
        val earth = 6_371_000.0
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLng = Math.toRadians(b.longitude - a.longitude)
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val h = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
            kotlin.math.cos(lat1) * kotlin.math.cos(lat2) *
            kotlin.math.sin(dLng / 2) * kotlin.math.sin(dLng / 2)
        return 2 * earth * kotlin.math.asin(kotlin.math.sqrt(h))
    }

    /** URL do OSRM com origem e todas as paradas como waypoints. */
    fun osrmUrl(origin: LatLng, stops: List<LatLng>): String {
        val coords = (listOf(origin) + stops)
            .joinToString(";") { "${it.longitude},${it.latitude}" }
        return "https://router.project-osrm.org/route/v1/driving/" +
            coords + "?overview=full&geometries=polyline&steps=false"
    }

    private fun fetchOsrmRoute(origin: LatLng, stops: List<LatLng>): RoadRoute? {
        val url = osrmUrl(origin, stops)
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "AlarmeAqui")
        }
        return try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parseOsrmResponse(body, origin, stops)
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    fun parseOsrmResponse(body: String, origin: LatLng, destination: LatLng): RoadRoute? =
        parseOsrmResponse(body, origin, listOf(destination))

    fun parseOsrmResponse(body: String, origin: LatLng, stops: List<LatLng>): RoadRoute? {
        val destination = stops.lastOrNull() ?: return null
        // Parse direto dos campos usados, sem depender de org.json
        // (quebra em teste unitário e é peso morto aqui).
        if (!body.contains("\"code\":\"Ok\"") &&
            !body.contains("\"code\": \"Ok\"")
        ) {
            return null
        }
        val geometry = Regex("\"geometry\"\\s*:\\s*\"([^\"]+)\"")
            .find(body)?.groupValues?.get(1) ?: return null
        // O OSRM devolve uma perna por parada e depois o total:
        // distances = [perna1, perna2, …, total]. Sem pernas (resposta
        // enxuta), o único valor é o total.
        val distances = Regex("\"distance\"\\s*:\\s*([0-9.]+)")
            .findAll(body).mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()
        val durations = Regex("\"duration\"\\s*:\\s*([0-9.]+)")
            .findAll(body).mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()
        val legs = parseLegs(distances, stops.size)
        val legDurations = parseLegs(durations, stops.size)
        val distance = legs?.sum() ?: distances.firstOrNull() ?: 0.0
        val duration = legDurations?.sum() ?: durations.firstOrNull() ?: 0.0
        val points = decodePolyline(geometry)
        if (points.size < 2) return null
        return RoadRoute(
            points = points,
            distanceMeters = distance,
            durationSeconds = duration,
            origin = origin,
            destination = destination,
            fetchedAtMillis = System.currentTimeMillis(),
            waypoints = stops,
            legDistancesMeters = legs ?: emptyList(),
            legDurationsSeconds = legDurations ?: emptyList(),
        )
    }

    /** Decodifica polyline codificada (precisão 5, padrão do OSRM/Google). */
    fun decodePolyline(encoded: String): List<LatLng> {
        val points = mutableListOf<LatLng>()
        var index = 0
        var lat = 0
        var lng = 0
        while (index < encoded.length) {
            var shift = 0
            var result = 0
            var byte: Int
            do {
                byte = encoded[index++].code - 63
                result = result or ((byte and 0x1f) shl shift)
                shift += 5
            } while (byte >= 0x20)
            lat += if (result and 1 != 0) (result shr 1).inv() else result shr 1
            shift = 0
            result = 0
            do {
                byte = encoded[index++].code - 63
                result = result or ((byte and 0x1f) shl shift)
                shift += 5
            } while (byte >= 0x20)
            lng += if (result and 1 != 0) (result shr 1).inv() else result shr 1
            points.add(LatLng(lat / 1e5, lng / 1e5))
        }
        return points
    }

    fun encodePolyline(points: List<LatLng>): String {
        val sb = StringBuilder()
        var prevLat = 0
        var prevLng = 0
        for (point in points) {
            val lat = Math.round(point.latitude * 1e5).toInt()
            val lng = Math.round(point.longitude * 1e5).toInt()
            encodeValue(lat - prevLat, sb)
            encodeValue(lng - prevLng, sb)
            prevLat = lat
            prevLng = lng
        }
        return sb.toString()
    }

    private fun encodeValue(value: Int, sb: StringBuilder) {
        var v = if (value < 0) (value shl 1).inv() else value shl 1
        while (v >= 0x20) {
            sb.append(((0x20 or (v and 0x1f)) + 63).toChar())
            v = v shr 5
        }
        sb.append((v + 63).toChar())
    }

    /**
     * Separa pernas do total: com N paradas o OSRM traz N pernas + total.
     * Qualquer outro formato devolve null (só o total é aproveitado).
     */
    fun parseLegs(values: List<Double>, stopCount: Int): List<Double>? {
        if (stopCount <= 0) return null
        return if (values.size == stopCount + 1) values.take(stopCount) else null
    }

    private fun routeToCache(route: RoadRoute): String = listOf(
        encodePolyline(route.points),
        route.distanceMeters.toString(),
        route.durationSeconds.toString(),
        route.origin.latitude.toString(),
        route.origin.longitude.toString(),
        route.destination.latitude.toString(),
        route.destination.longitude.toString(),
        route.fetchedAtMillis.toString(),
        route.waypoints.joinToString(";") { "${it.latitude},${it.longitude}" },
        route.legDistancesMeters.joinToString(","),
        route.legDurationsSeconds.joinToString(","),
    ).joinToString("\n")

    private fun routeFromCache(raw: String): RoadRoute {
        val parts = raw.split("\n")
        // 8 campos = cache antigo (destino simples); 11 = com paradas.
        require(parts.size == 8 || parts.size == 11)
        val waypoints = if (parts.size == 11 && parts[8].isNotBlank()) {
            parts[8].split(";").map { pair ->
                val (lat, lng) = pair.split(",")
                LatLng(lat.toDouble(), lng.toDouble())
            }
        } else {
            emptyList()
        }
        fun doubles(raw: String): List<Double> =
            if (raw.isBlank()) emptyList()
            else raw.split(",").map { it.toDouble() }
        return RoadRoute(
            points = decodePolyline(parts[0]),
            distanceMeters = parts[1].toDouble(),
            durationSeconds = parts[2].toDouble(),
            origin = LatLng(parts[3].toDouble(), parts[4].toDouble()),
            destination = LatLng(parts[5].toDouble(), parts[6].toDouble()),
            fetchedAtMillis = parts[7].toLong(),
            waypoints = waypoints,
            legDistancesMeters = if (parts.size == 11) doubles(parts[9]) else emptyList(),
            legDurationsSeconds = if (parts.size == 11) doubles(parts[10]) else emptyList(),
        )
    }
}
