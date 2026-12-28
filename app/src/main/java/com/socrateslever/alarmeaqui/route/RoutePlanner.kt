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
)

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
    fun routeFor(context: Context, origin: LatLng, destination: LatLng): RoadRoute? {
        val cached = cachedRoute(context)
        if (cached != null && !shouldRecalculate(cached, origin, destination)) {
            return cached
        }
        val fresh = fetchOsrmRoute(origin, destination) ?: return cached?.takeIf {
            sameDestination(it.destination, destination)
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

    fun shouldRecalculate(route: RoadRoute, origin: LatLng, destination: LatLng): Boolean {
        if (!sameDestination(route.destination, destination)) return true
        if (distanceMeters(route.origin, origin) >= RECALC_AFTER_METERS) return true
        return distanceToRouteMeters(route.points, origin) > DEVIATION_METERS
    }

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

    private fun fetchOsrmRoute(origin: LatLng, destination: LatLng): RoadRoute? {
        val url = "https://router.project-osrm.org/route/v1/driving/" +
            "${origin.longitude},${origin.latitude};" +
            "${destination.longitude},${destination.latitude}" +
            "?overview=full&geometries=polyline"
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "AlarmeAqui")
        }
        return try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parseOsrmResponse(body, origin, destination)
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    fun parseOsrmResponse(body: String, origin: LatLng, destination: LatLng): RoadRoute? {
        // Parse direto dos campos usados, sem depender de org.json
        // (quebra em teste unitário e é peso morto aqui).
        if (!body.contains("\"code\":\"Ok\"") &&
            !body.contains("\"code\": \"Ok\"")
        ) {
            return null
        }
        val geometry = Regex("\"geometry\"\\s*:\\s*\"([^\"]+)\"")
            .find(body)?.groupValues?.get(1) ?: return null
        val distance = Regex("\"distance\"\\s*:\\s*([0-9.]+)")
            .find(body)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val duration = Regex("\"duration\"\\s*:\\s*([0-9.]+)")
            .find(body)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val points = decodePolyline(geometry)
        if (points.size < 2) return null
        return RoadRoute(
            points = points,
            distanceMeters = distance,
            durationSeconds = duration,
            origin = origin,
            destination = destination,
            fetchedAtMillis = System.currentTimeMillis(),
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

    private fun routeToCache(route: RoadRoute): String = listOf(
        encodePolyline(route.points),
        route.distanceMeters.toString(),
        route.durationSeconds.toString(),
        route.origin.latitude.toString(),
        route.origin.longitude.toString(),
        route.destination.latitude.toString(),
        route.destination.longitude.toString(),
        route.fetchedAtMillis.toString(),
    ).joinToString("\n")

    private fun routeFromCache(raw: String): RoadRoute {
        val parts = raw.split("\n")
        require(parts.size == 8)
        return RoadRoute(
            points = decodePolyline(parts[0]),
            distanceMeters = parts[1].toDouble(),
            durationSeconds = parts[2].toDouble(),
            origin = LatLng(parts[3].toDouble(), parts[4].toDouble()),
            destination = LatLng(parts[5].toDouble(), parts[6].toDouble()),
            fetchedAtMillis = parts[7].toLong(),
        )
    }
}
