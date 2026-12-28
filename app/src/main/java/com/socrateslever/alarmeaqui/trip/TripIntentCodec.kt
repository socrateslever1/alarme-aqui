package com.socrateslever.alarmeaqui.trip

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Paradas do roteiro viajando no Intent que inicia o serviço, para o
 * monitoramento começar sem esperar leitura do banco. O banco continua
 * sendo a fonte para restaurar depois de reiniciar.
 */
object TripIntentCodec {
    fun encode(stops: List<TripStop>): String = stops.joinToString("\n") { stop ->
        listOf(
            stop.id,
            URLEncoder.encode(stop.name, "UTF-8"),
            stop.latitude.toString(),
            stop.longitude.toString(),
            stop.radiusMeters.toString(),
        ).joinToString("\t")
    }

    fun decode(raw: String?): List<TripStop> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            val parts = line.split("\t")
            if (parts.size != 5) return@mapNotNull null
            runCatching {
                TripStop(
                    id = parts[0],
                    name = URLDecoder.decode(parts[1], "UTF-8"),
                    latitude = parts[2].toDouble(),
                    longitude = parts[3].toDouble(),
                    radiusMeters = parts[4].toDouble(),
                )
            }.getOrNull()
        }
    }
}
