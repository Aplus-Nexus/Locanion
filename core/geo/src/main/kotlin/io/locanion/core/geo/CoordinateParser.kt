package io.locanion.core.geo

import java.util.Locale
import kotlin.math.abs

/** Smart parsing of user-entered or pasted coordinates (decimal, DMS, URLs, geo: URIs). */
object CoordinateParser {

    data class Result(
        val point: LatLng,
        /** Input was "lng, lat" and has been swapped automatically (one value outside +-90). */
        val autoSwapped: Boolean = false,
        /** Input looks like "lng, lat" in China; caller should offer a one-tap swap. */
        val suspectSwapped: Boolean = false,
    ) {
        val swappedAlternative: LatLng get() = LatLng(point.lng, point.lat)
    }

    private val NUMBER = Regex("""[-+]?\d+(?:\.\d+)?""")
    private val DMS = Regex(
        """([NSEWnsew北南东西])?\s*([-+]?\d+(?:\.\d+)?)\s*(?:°|º|度|d)\s*""" +
            """(?:(\d+(?:\.\d+)?)\s*(?:'|′|’|分|m)\s*)?""" +
            """(?:(\d+(?:\.\d+)?)\s*(?:"|″|”|''|秒|s)\s*)?""" +
            """([NSEWnsew北南东西])?"""
    )

    fun parse(raw: String): Result? {
        val text = raw.trim()
            .replace('，', ',').replace('；', ';').replace('：', ':').replace('－', '-')
            .replace("北纬", "N").replace("南纬", "S").replace("东经", "E").replace("西经", "W")
            .replace("纬度", "").replace("经度", "")
        if (text.isEmpty()) return null
        return parseDms(text) ?: parseDecimal(text)
    }

    private fun parseDms(text: String): Result? {
        val matches = DMS.findAll(text).toList()
        if (matches.size < 2) return null
        var lat: Double? = null
        var lng: Double? = null
        val ordered = mutableListOf<Double>()
        for (m in matches.take(2)) {
            val deg = m.groupValues[2].toDouble()
            val min = m.groupValues[3].toDoubleOrNull() ?: 0.0
            val sec = m.groupValues[4].toDoubleOrNull() ?: 0.0
            if (min >= 60 || sec >= 60) return null
            val hemi = (m.groupValues[1].ifEmpty { m.groupValues[5] }).uppercase(Locale.ROOT)
            var v = abs(deg) + min / 60.0 + sec / 3600.0
            if (deg < 0 || hemi == "S" || hemi == "W" || hemi == "南" || hemi == "西") v = -v
            when (hemi) {
                "N", "S", "北", "南" -> lat = v
                "E", "W", "东", "西" -> lng = v
                else -> ordered += v
            }
        }
        if (lat == null) lat = ordered.removeFirstOrNull()
        if (lng == null) lng = ordered.removeFirstOrNull()
        val p = LatLng(lat ?: return null, lng ?: return null)
        return if (p.isValid) Result(p) else null
    }

    private fun parseDecimal(text: String): Result? {
        val nums = NUMBER.findAll(text).map { it.value.toDouble() }.toList()
        if (nums.size < 2) return null
        // Prefer the first pair that forms a valid coordinate (skips e.g. "z=15" prefixes poorly placed).
        for (i in 0 until nums.size - 1) {
            val a = nums[i]
            val b = nums[i + 1]
            classify(a, b)?.let { return it }
        }
        return null
    }

    private fun classify(a: Double, b: Double): Result? {
        if (abs(a) <= 90 && abs(b) <= 180) {
            val suspect = a in 73.0..136.0 && b in 3.0..54.0
            return Result(LatLng(a, b), suspectSwapped = suspect)
        }
        if (abs(a) <= 180 && abs(b) <= 90) return Result(LatLng(b, a), autoSwapped = true)
        return null
    }

    fun formatDecimal(p: LatLng, digits: Int = 6): String =
        "%.${digits}f, %.${digits}f".format(Locale.US, p.lat, p.lng)

    fun formatDms(p: LatLng): String = "${dms(p.lat, "N", "S")}  ${dms(p.lng, "E", "W")}"

    private fun dms(v: Double, pos: String, neg: String): String {
        val a = abs(v)
        var d = a.toInt()
        var m = ((a - d) * 60).toInt()
        var s = ((a - d) * 60 - m) * 60
        if (s >= 59.995) { s = 0.0; m += 1 }
        if (m >= 60) { m = 0; d += 1 }
        return "%d°%02d′%05.2f″%s".format(Locale.US, d, m, s, if (v >= 0) pos else neg)
    }
}
