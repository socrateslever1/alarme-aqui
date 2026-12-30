package com.socrateslever.alarmeaqui.data

import android.content.Context
import com.socrateslever.alarmeaqui.BuildConfig
import com.socrateslever.alarmeaqui.trip.DangerCategory
import com.socrateslever.alarmeaqui.trip.SharedDangerLogic
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Base compartilhada de perigos (Supabase/PostgREST).
 *
 * Só a chave pública anon entra aqui, com RLS no servidor: leitura
 * pública, inserir perigo, confirmar/reportar por função. Nada de
 * identidade: o aparelho manda só um hash aleatório guardado nele,
 * para o limite diário e para não confirmar duas vezes. Quem marcou
 * nunca aparece para ninguém.
 *
 * Sem URL/chave configuradas, tudo continua local e os perigos
 * compartilhados ficam na fila (pendingSync) até a base existir.
 */
@Singleton
class SharedDangerClient @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs
        get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && anonKey.isNotBlank()

    val baseUrl: String
        get() = prefs.getString(KEY_URL, null)?.trim()?.trimEnd('/')
            ?: BuildConfig.SUPABASE_URL.trim().trimEnd('/')

    val anonKey: String
        get() = prefs.getString(KEY_ANON, null)?.trim()
            ?: BuildConfig.SUPABASE_ANON_KEY.trim()

    fun saveConfig(url: String, anonKey: String) {
        prefs.edit()
            .putString(KEY_URL, url.trim().trimEnd('/'))
            .putString(KEY_ANON, anonKey.trim())
            .apply()
    }

    /** Hash aleatório deste aparelho; não identifica a pessoa. */
    fun deviceHash(): String {
        var deviceId = prefs.getString(KEY_DEVICE, null)
        if (deviceId.isNullOrBlank()) {
            deviceId = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE, deviceId).apply()
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(deviceId.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    var lastSyncAt: Long
        get() = prefs.getLong(KEY_LAST_SYNC, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC, value).apply()

    fun pendingVotes(): Set<String> =
        prefs.getStringSet(KEY_PENDING_VOTES, emptySet()) ?: emptySet()

    fun addPendingVote(vote: String) {
        prefs.edit().putStringSet(KEY_PENDING_VOTES, pendingVotes() + vote).apply()
    }

    fun removePendingVote(vote: String) {
        prefs.edit().putStringSet(KEY_PENDING_VOTES, pendingVotes() - vote).apply()
    }

    data class RemoteDanger(
        val remoteId: String,
        val category: String,
        val name: String,
        val note: String,
        val latitude: Double,
        val longitude: Double,
        val radiusMeters: Double,
        val confirmations: Int,
        val reports: Int,
        val createdAt: Long,
        val lastConfirmedAt: Long,
    )

    /** Perigos compartilhados ao redor de um ponto (caixa limitada). */
    suspend fun fetchNearby(
        latitude: Double,
        longitude: Double,
        radiusKm: Double = 60.0,
    ): List<RemoteDanger>? {
        if (!isConfigured) return null
        val box = SharedDangerLogic.boundingBox(latitude, longitude, radiusKm)
        val query = "select=id,category,name,note,latitude,longitude," +
            "radius_meters,confirmations,reports,created_at,last_confirmed_at" +
            "&latitude=gte.${box.minLat}&latitude=lte.${box.maxLat}" +
            "&longitude=gte.${box.minLng}&longitude=lte.${box.maxLng}" +
            "&order=created_at.desc&limit=300"
        val body = request("GET", "/rest/v1/shared_dangers?$query") ?: return null
        return parseRemoteDangers(body)
    }

    /** Sobe um perigo compartilhado; devolve o id remoto ou null. */
    suspend fun insert(danger: DangerPoint): String? {
        if (!isConfigured) return null
        val payload = buildString {
            append("{")
            append("\"category\":${jsonString(danger.category)},")
            append("\"name\":${jsonString(danger.name)},")
            append("\"note\":${jsonString(danger.note)},")
            append("\"latitude\":${danger.latitude},")
            append("\"longitude\":${danger.longitude},")
            append("\"radius_meters\":${danger.radiusMeters},")
            append("\"device_hash\":${jsonString(deviceHash())}")
            append("}")
        }
        val body = request(
            "POST", "/rest/v1/shared_dangers?select=id", payload,
            prefer = "return=representation",
        ) ?: return null
        return Regex(""""id"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)
    }

    /** "Ainda está lá" (confirm=true) ou "não existe mais" (false). */
    suspend fun vote(remoteId: String, confirm: Boolean): Boolean {
        if (!isConfigured) return false
        val function = if (confirm) "confirm_danger" else "report_danger"
        val payload = "{\"p_danger_id\":${jsonString(remoteId)}," +
            "\"p_device_hash\":${jsonString(deviceHash())}}"
        return request("POST", "/rest/v1/rpc/$function", payload) != null
    }

    /** Testa a base: leitura vazia ao redor de Manaus. */
    suspend fun testConnection(): Boolean =
        fetchNearby(-3.1190, -60.0217, radiusKm = 1.0) != null

    private suspend fun request(
        method: String,
        path: String,
        payload: String? = null,
        prefer: String? = null,
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(baseUrl + path).openConnection()
                as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("apikey", anonKey)
                setRequestProperty("Authorization", "Bearer $anonKey")
                setRequestProperty("Content-Type", "application/json")
                if (prefer != null) setRequestProperty("Prefer", prefer)
                if (payload != null) doOutput = true
            }
            try {
                if (payload != null) {
                    connection.outputStream.use {
                        it.write(payload.toByteArray(Charsets.UTF_8))
                    }
                }
                val code = connection.responseCode
                if (code !in 200..299) return@runCatching null
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    companion object {
        private const val PREFS = "shared_dangers"
        private const val KEY_URL = "supabase_url"
        private const val KEY_ANON = "supabase_anon_key"
        private const val KEY_DEVICE = "device_id"
        private const val KEY_LAST_SYNC = "last_sync_at"
        private const val KEY_PENDING_VOTES = "pending_votes"

        fun jsonString(value: String): String = buildString {
            append('"')
            for (char in value) {
                when (char) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (char.code < 0x20) {
                        append("\\u%04x".format(char.code))
                    } else {
                        append(char)
                    }
                }
            }
            append('"')
        }

        private fun stringField(obj: String, field: String): String? =
            Regex(""""$field"\s*:\s*"((?:[^"\\]|\\.)*)"""")
                .find(obj)?.groupValues?.get(1)
                ?.replace("\\\"", "\"")?.replace("\\\\", "\\")

        private fun doubleField(obj: String, field: String): Double? =
            Regex(""""$field"\s*:\s*(-?[0-9.]+(?:[eE]-?[0-9]+)?)""")
                .find(obj)?.groupValues?.get(1)?.toDoubleOrNull()

        private fun intField(obj: String, field: String): Int =
            doubleField(obj, field)?.toInt() ?: 0

        private fun timeField(obj: String, field: String): Long {
            val raw = stringField(obj, field) ?: return 0L
            return runCatching { Instant.parse(raw).toEpochMilli() }
                .getOrDefault(0L)
        }

        /** Parse sem org.json (quebra em teste unitário), como o OSRM. */
        fun parseRemoteDangers(body: String): List<RemoteDanger> {
            val objects = Regex("""\{[^{}]*\}""").findAll(body)
            return objects.mapNotNull { match ->
                val obj = match.value
                val id = stringField(obj, "id") ?: return@mapNotNull null
                val lat = doubleField(obj, "latitude") ?: return@mapNotNull null
                val lng = doubleField(obj, "longitude") ?: return@mapNotNull null
                RemoteDanger(
                    remoteId = id,
                    category = DangerCategory.fromName(
                        stringField(obj, "category"),
                    ).name,
                    name = stringField(obj, "name").orEmpty(),
                    note = stringField(obj, "note").orEmpty(),
                    latitude = lat,
                    longitude = lng,
                    radiusMeters = doubleField(obj, "radius_meters") ?: 1_000.0,
                    confirmations = intField(obj, "confirmations"),
                    reports = intField(obj, "reports"),
                    createdAt = timeField(obj, "created_at"),
                    lastConfirmedAt = timeField(obj, "last_confirmed_at"),
                )
            }.toList()
        }
    }
}
