package io.locanion.feature.map

import io.locanion.core.geo.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Place(val name: String, val detail: String, val point: LatLng)

/** User-triggered place search via OSM Nominatim (WGS-84 results). Nothing is sent in the background. */
object PlaceSearch {
    suspend fun search(query: String): List<Place> = withContext(Dispatchers.IO) {
        val url = URL(
            "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=8&accept-language=zh-CN&q=" +
                URLEncoder.encode(query, "UTF-8")
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "Locanion/1.0 (Android)")
        }
        try {
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val display = o.optString("display_name")
                Place(
                    name = o.optString("name").ifBlank { display.substringBefore(',') },
                    detail = display,
                    point = LatLng(o.getString("lat").toDouble(), o.getString("lon").toDouble()),
                )
            }
        } finally {
            conn.disconnect()
        }
    }
}
