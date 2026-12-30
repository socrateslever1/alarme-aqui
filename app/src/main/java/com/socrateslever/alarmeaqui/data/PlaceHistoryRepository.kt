package com.socrateslever.alarmeaqui.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.android.gms.maps.model.LatLng
import com.socrateslever.alarmeaqui.data.places.isValidPlaceCoordinate
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

data class PlaceHistoryEntry(
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val lastUsedAt: Long,
    val useCount: Int,
) {
    val key: String get() = keyOf(name, latitude, longitude)

    companion object {
        fun keyOf(name: String, latitude: Double, longitude: Double): String =
            "${name.trim().lowercase()}|${"%.5f".format(latitude)}|${"%.5f".format(longitude)}"
    }
}

/**
 * Local destination history. Reusing a place from here costs zero Places API
 * calls: name and coordinates are already on the device.
 */
interface PlaceHistoryStore {
    val historyFlow: Flow<List<PlaceHistoryEntry>>
    suspend fun record(
        name: String,
        address: String,
        latitude: Double,
        longitude: Double,
        now: Long = System.currentTimeMillis(),
    )
    suspend fun remove(entry: PlaceHistoryEntry)
    suspend fun clear()
    suspend fun recordIfAbsent(name: String, latitude: Double, longitude: Double)
}

@Singleton
class PlaceHistoryRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : PlaceHistoryStore {
    private val historyKey = stringPreferencesKey("place_history_json")

    override val historyFlow: Flow<List<PlaceHistoryEntry>> = context.dataStore.data.map { prefs ->
        decode(prefs[historyKey]).sortedWith(
            compareByDescending<PlaceHistoryEntry> { it.useCount }
                .thenByDescending { it.lastUsedAt }
        )
    }

    override suspend fun record(
        name: String,
        address: String,
        latitude: Double,
        longitude: Double,
        now: Long,
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        if (!LatLng(latitude, longitude).isValidPlaceCoordinate()) return
        val current = historyFlow.first()
        val key = PlaceHistoryEntry.keyOf(cleanName, latitude, longitude)
        val existing = current.firstOrNull { it.key == key }
        val updated = PlaceHistoryEntry(
            name = cleanName,
            address = address.trim().ifBlank { existing?.address.orEmpty() },
            latitude = latitude,
            longitude = longitude,
            lastUsedAt = now,
            useCount = (existing?.useCount ?: 0) + 1,
        )
        save((listOf(updated) + current.filter { it.key != key }).take(MAX_ENTRIES))
    }

    override suspend fun remove(entry: PlaceHistoryEntry) {
        save(historyFlow.first().filter { it.key != entry.key })
    }

    override suspend fun recordIfAbsent(name: String, latitude: Double, longitude: Double) {
        if (name.isBlank()) return
        if (!LatLng(latitude, longitude).isValidPlaceCoordinate()) return
        val current = historyFlow.first()
        val key = PlaceHistoryEntry.keyOf(name.trim(), latitude, longitude)
        if (current.none { it.key == key }) {
            val seeded = PlaceHistoryEntry(
                name.trim(), "", latitude, longitude, System.currentTimeMillis(), 1,
            )
            save((current + seeded).take(MAX_ENTRIES))
        }
    }

    override suspend fun clear() {
        context.dataStore.edit { it.remove(historyKey) }
    }

    private suspend fun save(entries: List<PlaceHistoryEntry>) {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(
                JSONObject()
                    .put("name", e.name)
                    .put("address", e.address)
                    .put("lat", e.latitude)
                    .put("lng", e.longitude)
                    .put("lastUsedAt", e.lastUsedAt)
                    .put("useCount", e.useCount)
            )
        }
        context.dataStore.edit { it[historyKey] = array.toString() }
    }

    private fun decode(json: String?): List<PlaceHistoryEntry> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                PlaceHistoryEntry(
                    name = o.optString("name"),
                    address = o.optString("address"),
                    latitude = o.optDouble("lat"),
                    longitude = o.optDouble("lng"),
                    lastUsedAt = o.optLong("lastUsedAt"),
                    useCount = o.optInt("useCount", 1),
                )
            }.filter {
                it.name.isNotBlank() &&
                    LatLng(it.latitude, it.longitude).isValidPlaceCoordinate()
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        const val MAX_ENTRIES = 50

        /** Accent/case-insensitive local filter; no network involved. */
        fun filter(entries: List<PlaceHistoryEntry>, query: String): List<PlaceHistoryEntry> {
            val q = normalize(query)
            if (q.isBlank()) return entries
            return entries.filter {
                normalize(it.name).contains(q) || normalize(it.address).contains(q)
            }
        }

        fun normalize(text: String): String =
            Normalizer.normalize(text.lowercase().trim(), Normalizer.Form.NFD)
                .replace(Regex("\\p{Mn}+"), "")
    }
}
