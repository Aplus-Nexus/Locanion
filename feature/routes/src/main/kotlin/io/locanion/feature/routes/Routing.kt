package io.locanion.feature.routes

import io.locanion.core.geo.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

enum class RoadProfile(val osrm: String, val fossgis: String) {
    FOOT("foot", "routed-foot"), BIKE("bike", "routed-bike"), CAR("driving", "routed-car")
}

/** User-triggered OSRM routing. Results are WGS-84 (OSM data). */
object Routing {
    suspend fun route(base: String, profile: RoadProfile, waypoints: List<LatLng>): List<LatLng> = withContext(Dispatchers.IO) {
        require(waypoints.size >= 2)
        val root = base.trim().trimEnd('/')
        // FOSSGIS (routing.openstreetmap.de) hosts one OSRM instance per profile under /routed-*/.
        val prefix = if ("routing.openstreetmap.de" in root) "$root/${profile.fossgis}/route/v1/driving"
        else "$root/route/v1/${profile.osrm}"
        val coords = waypoints.joinToString(";") { "%.7f,%.7f".format(Locale.US, it.lng, it.lat) }
        val conn = (URL("$prefix/$coords?overview=full&geometries=geojson&steps=false").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "Locanion/1.0 (Android)")
        }
        try {
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(body) }.getOrNull() ?: error("HTTP $code")
            if (json.optString("code") != "Ok") error(json.optString("message").ifBlank { json.optString("code", "HTTP $code") })
            val coordsArr = json.getJSONArray("routes").getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
            (0 until coordsArr.length()).map { i ->
                val c = coordsArr.getJSONArray(i)
                LatLng(c.getDouble(1), c.getDouble(0))
            }
        } finally {
            conn.disconnect()
        }
    }
}

/** Douglas–Peucker in a local equirectangular frame; used to keep imported tracks editable. */
object Simplify {
    fun run(points: List<LatLng>, toleranceM: Double): List<LatLng> {
        if (points.size < 3) return points
        val lat0 = Math.toRadians(points.first().lat)
        val k = 111_320.0
        val xs = DoubleArray(points.size) { points[it].lng * k * Math.cos(lat0) }
        val ys = DoubleArray(points.size) { points[it].lat * k }
        val keep = BooleanArray(points.size).also { it[0] = true; it[points.lastIndex] = true }
        val stack = ArrayDeque<Pair<Int, Int>>().apply { add(0 to points.lastIndex) }
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            var maxD = 0.0; var idx = -1
            val dx = xs[b] - xs[a]; val dy = ys[b] - ys[a]
            val len2 = dx * dx + dy * dy
            for (i in a + 1 until b) {
                val t = if (len2 == 0.0) 0.0 else (((xs[i] - xs[a]) * dx + (ys[i] - ys[a]) * dy) / len2).coerceIn(0.0, 1.0)
                val px = xs[a] + t * dx - xs[i]; val py = ys[a] + t * dy - ys[i]
                val d = px * px + py * py
                if (d > maxD) { maxD = d; idx = i }
            }
            if (idx >= 0 && maxD > toleranceM * toleranceM) {
                keep[idx] = true
                stack.add(a to idx); stack.add(idx to b)
            }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }
}
