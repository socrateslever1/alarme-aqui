package com.socrateslever.alarmeaqui.trip

import java.text.Normalizer

/** Categorias de perigo, em PT na tela. */
enum class DangerCategory(val labelPt: String, val expiryMillis: Long) {
    TRECHO_RUIM("Trecho ruim", 30L * 24 * 60 * 60 * 1000),
    BURACO("Buraco", 30L * 24 * 60 * 60 * 1000),
    ALAGAMENTO("Alagamento", 3L * 24 * 60 * 60 * 1000),
    ACIDENTE("Acidente", 12L * 60 * 60 * 1000),
    ASSALTO_RISCO("Assalto / risco", 30L * 24 * 60 * 60 * 1000),
    OUTRO("Outro perigo", 30L * 24 * 60 * 60 * 1000),
    ;

    companion object {
        fun fromName(name: String?): DangerCategory =
            entries.firstOrNull { it.name == name } ?: OUTRO
    }
}

object SharedDangerLogic {

    const val MAX_SHARED_PER_DAY = 10
    const val MAX_NOTE_LENGTH = 120

    /** Quando o perigo some do mapa se ninguém confirmar de novo. */
    fun expiresAt(category: DangerCategory, lastConfirmedAt: Long): Long =
        lastConfirmedAt + category.expiryMillis

    fun isExpired(category: DangerCategory, lastConfirmedAt: Long, now: Long): Boolean =
        now > expiresAt(category, lastConfirmedAt)

    /**
     * Reportes derrubam o perigo: com 3+ reportes e mais reportes que
     * confirmações, ele sai do mapa (quem marcou nunca é mostrado).
     */
    fun isRemovedByReports(confirmations: Int, reports: Int): Boolean =
        reports >= 3 && reports > confirmations

    fun isVisible(
        category: DangerCategory,
        lastConfirmedAt: Long,
        confirmations: Int,
        reports: Int,
        now: Long,
    ): Boolean = !isExpired(category, lastConfirmedAt, now) &&
        !isRemovedByReports(confirmations, reports)

    /** Limite diário de marcações compartilhadas por aparelho. */
    fun canShareToday(sharedTodayCount: Int): Boolean =
        sharedTodayCount < MAX_SHARED_PER_DAY

    private val blockedWords = listOf(
        "porra", "caralho", "merda", "puta", "puto", "viado", "buceta",
        "cuzao", "foda", "fdp", "arrombado", "desgracado",
    )
    private val phoneRegex = Regex("""(\+?\d[\s().-]*){8,}""")
    private val emailRegex = Regex("""[\w.+-]+@[\w-]+\.[\w.]+""")
    private val cpfRegex = Regex("""\d{3}\.?\d{3}\.?\d{3}-?\d{2}""")

    private fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")

    /**
     * Nota pública limpa: corta tamanho, tira palavrão e dado pessoal
     * (telefone, e-mail, CPF). Devolve null se sobrar nada aproveitável
     * ou se a nota era só dado pessoal/palavrão.
     */
    fun cleanNote(raw: String): String? {
        var note = raw.trim().take(MAX_NOTE_LENGTH)
        if (note.isBlank()) return null
        if (emailRegex.containsMatchIn(note) || cpfRegex.containsMatchIn(note) ||
            phoneRegex.containsMatchIn(note)
        ) {
            return null
        }
        val normalized = normalize(note)
        for (word in blockedWords) {
            if (Regex("""\b$word\b""").containsMatchIn(normalized)) return null
        }
        return note.takeIf { it.length >= 3 }
    }

    /** "há 5 min", "há 3 h", "há 2 dias" — idade do perigo na tela. */
    fun ageLabelPt(createdAt: Long, now: Long): String {
        val diff = (now - createdAt).coerceAtLeast(0)
        val minutes = diff / 60_000
        return when {
            minutes < 1 -> "agora"
            minutes < 60 -> "há $minutes min"
            minutes < 24 * 60 -> "há ${minutes / 60} h"
            else -> {
                val days = minutes / (24 * 60)
                if (days == 1L) "há 1 dia" else "há $days dias"
            }
        }
    }

    /**
     * Mescla perigos meus + compartilhados sem duplicar: mesmo remoteId
     * ou mesmo ponto (<= 30 m) e mesma categoria contam uma vez, e a
     * versão minha (editável) ganha da cópia compartilhada.
     */
    fun <T> mergeDangers(
        mine: List<T>,
        shared: List<T>,
        remoteIdOf: (T) -> String?,
        latitudeOf: (T) -> Double,
        longitudeOf: (T) -> Double,
        categoryOf: (T) -> String,
    ): List<T> {
        val result = mine.toMutableList()
        for (candidate in shared) {
            val remoteId = remoteIdOf(candidate)
            val duplicate = result.any { existing ->
                (remoteId != null && remoteIdOf(existing) == remoteId) ||
                    (categoryOf(existing) == categoryOf(candidate) &&
                        haversineMeters(
                            latitudeOf(existing), longitudeOf(existing),
                            latitudeOf(candidate), longitudeOf(candidate),
                        ) <= 30.0)
            }
            if (!duplicate) result += candidate
        }
        return result
    }

    /** Caixa de busca ao redor de um ponto: nunca o Brasil inteiro. */
    data class BoundingBox(
        val minLat: Double,
        val maxLat: Double,
        val minLng: Double,
        val maxLng: Double,
    )

    fun boundingBox(latitude: Double, longitude: Double, radiusKm: Double): BoundingBox {
        val latDelta = radiusKm / 111.0
        val lngDelta = radiusKm / (111.0 * kotlin.math.cos(Math.toRadians(latitude))
            .coerceAtLeast(0.2))
        return BoundingBox(
            minLat = (latitude - latDelta).coerceAtLeast(-90.0),
            maxLat = (latitude + latDelta).coerceAtMost(90.0),
            minLng = (longitude - lngDelta).coerceAtLeast(-180.0),
            maxLng = (longitude + lngDelta).coerceAtMost(180.0),
        )
    }
}
