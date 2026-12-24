package io.locanion.core.database

import io.locanion.core.geo.LatLng
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.json.JSONArray
import org.json.JSONObject

enum class FavoriteSort { RECENT, NAME, CREATED }

class FavoritesRepository(private val dao: FavoriteDao) {

    fun observe(query: Flow<String>, group: Flow<String?>, sort: Flow<FavoriteSort>): Flow<List<Favorite>> =
        combine(dao.observeAll(), query, group, sort) { all, q, g, s ->
            all.asSequence()
                .filter { g == null || it.groupName == g }
                .filter {
                    q.isBlank() || it.name.contains(q, true) || it.note.contains(q, true) || it.groupName.contains(q, true)
                }
                .sortedWith(
                    compareByDescending<Favorite> { it.pinned }.then(
                        when (s) {
                            FavoriteSort.RECENT -> compareByDescending { maxOf(it.lastUsedAt, it.createdAt) }
                            FavoriteSort.NAME -> compareBy(java.text.Collator.getInstance(java.util.Locale.CHINA)) { it.name }
                            FavoriteSort.CREATED -> compareByDescending { it.createdAt }
                        }
                    )
                ).toList()
        }

    fun observeAll(): Flow<List<Favorite>> = dao.observeAll()

    suspend fun save(f: Favorite): Long = dao.upsert(f)
    suspend fun delete(f: Favorite) = dao.delete(f)
    suspend fun touch(id: Long) = dao.touch(id)
    suspend fun get(id: Long) = dao.get(id)

    suspend fun exportJson(): String {
        val arr = JSONArray()
        dao.all().forEach { f ->
            arr.put(JSONObject().apply {
                put("name", f.name); put("lat", f.lat); put("lng", f.lng)
                put("altitude", f.altitude); put("accuracy", f.accuracy.toDouble())
                put("note", f.note); put("group", f.groupName); put("pinned", f.pinned)
                put("createdAt", f.createdAt)
            })
        }
        return JSONObject().put("format", "locanion-favorites").put("version", 1).put("crs", "WGS-84")
            .put("items", arr).toString(2)
    }

    suspend fun exportCsv(): String = buildString {
        append("name,lat,lng,altitude,accuracy,group,note,pinned\n")
        dao.all().forEach { f ->
            append(listOf(f.name, f.lat, f.lng, f.altitude, f.accuracy, f.groupName, f.note, f.pinned)
                .joinToString(",") { csv(it.toString()) }).append('\n')
        }
    }

    /** Imports JSON or CSV (auto-detected). Returns the number of imported items. */
    suspend fun import(text: String): Int {
        val trimmed = text.trimStart('﻿', ' ', '\n', '\r', '\t')
        val items = if (trimmed.startsWith("{") || trimmed.startsWith("[")) parseJson(trimmed) else parseCsv(trimmed)
        dao.insertAll(items)
        return items.size
    }

    private fun parseJson(text: String): List<Favorite> {
        val arr = if (text.startsWith("[")) JSONArray(text) else JSONObject(text).getJSONArray("items")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val lat = o.optDouble("lat"); val lng = o.optDouble("lng", o.optDouble("lon"))
            if (!LatLng(lat, lng).isValid) return@mapNotNull null
            Favorite(
                name = o.optString("name", "未命名"), lat = lat, lng = lng,
                altitude = o.optDouble("altitude", Defaults.ALTITUDE),
                accuracy = o.optDouble("accuracy", Defaults.ACCURACY.toDouble()).toFloat(),
                note = o.optString("note"), groupName = o.optString("group"),
                pinned = o.optBoolean("pinned"), createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            )
        }
    }

    private fun parseCsv(text: String): List<Favorite> {
        val rows = text.lines().filter { it.isNotBlank() }.map(::splitCsv)
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.trim().lowercase() }
        val hasHeader = "lat" in header
        val idx = { key: String, def: Int -> header.indexOf(key).takeIf { hasHeader && it >= 0 } ?: def }
        val iName = idx("name", 0); val iLat = idx("lat", 1); val iLng = idx("lng", 2)
        val iAlt = idx("altitude", 3); val iAcc = idx("accuracy", 4); val iGroup = idx("group", 5)
        val iNote = idx("note", 6); val iPin = idx("pinned", 7)
        return rows.drop(if (hasHeader) 1 else 0).mapNotNull { r ->
            val lat = r.getOrNull(iLat)?.toDoubleOrNull() ?: return@mapNotNull null
            val lng = r.getOrNull(iLng)?.toDoubleOrNull() ?: return@mapNotNull null
            if (!LatLng(lat, lng).isValid) return@mapNotNull null
            Favorite(
                name = r.getOrNull(iName)?.ifBlank { null } ?: "未命名", lat = lat, lng = lng,
                altitude = r.getOrNull(iAlt)?.toDoubleOrNull() ?: Defaults.ALTITUDE,
                accuracy = r.getOrNull(iAcc)?.toFloatOrNull() ?: Defaults.ACCURACY,
                groupName = r.getOrNull(iGroup).orEmpty(), note = r.getOrNull(iNote).orEmpty(),
                pinned = r.getOrNull(iPin)?.toBooleanStrictOrNull() ?: false,
            )
        }
    }

    private fun csv(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    private fun splitCsv(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && line.getOrNull(i + 1) == '"' -> { sb.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { out += sb.toString(); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        out += sb.toString()
        return out
    }
}

class RoutesRepository(private val dao: RouteDao) {
    fun observe(): Flow<List<SavedRoute>> = dao.observeAll()
    suspend fun save(r: SavedRoute): Long = dao.upsert(r.copy(updatedAt = System.currentTimeMillis()))
    suspend fun delete(r: SavedRoute) = dao.delete(r)
}

class HistoryRepository(private val dao: HistoryDao) {
    fun observe(): Flow<List<HistoryEntry>> = dao.observeRecent()
    suspend fun add(p: LatLng, label: String = "") {
        dao.insert(HistoryEntry(lat = p.lat, lng = p.lng, label = label))
        dao.trim()
    }
}
