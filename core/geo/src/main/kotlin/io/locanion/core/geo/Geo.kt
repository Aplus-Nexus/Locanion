package io.locanion.core.geo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Spherical geometry on the mean Earth sphere (IUGG mean radius). */
object Geo {
    const val EARTH_RADIUS_M = 6371008.8

    private fun Double.rad() = this * PI / 180.0
    private fun Double.deg() = this * 180.0 / PI

    fun distance(a: LatLng, b: LatLng): Double {
        val dLat = (b.lat - a.lat).rad()
        val dLng = (b.lng - a.lng).rad()
        val h = sin(dLat / 2).let { it * it } +
            cos(a.lat.rad()) * cos(b.lat.rad()) * sin(dLng / 2).let { it * it }
        return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** Initial bearing from [a] to [b], degrees clockwise from north in [0, 360). */
    fun bearing(a: LatLng, b: LatLng): Double {
        val p1 = a.lat.rad()
        val p2 = b.lat.rad()
        val dl = (b.lng - a.lng).rad()
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return normalizeBearing(atan2(y, x).deg())
    }

    fun destination(start: LatLng, bearingDeg: Double, distanceM: Double): LatLng {
        if (distanceM == 0.0) return start
        val d = distanceM / EARTH_RADIUS_M
        val t = bearingDeg.rad()
        val p1 = start.lat.rad()
        val l1 = start.lng.rad()
        val p2 = asin(sin(p1) * cos(d) + cos(p1) * sin(d) * cos(t))
        val l2 = l1 + atan2(sin(t) * sin(d) * cos(p1), cos(d) - sin(p1) * sin(p2))
        return LatLng(p2.deg(), normalizeLng(l2.deg()))
    }

    /** Great-circle (slerp) interpolation, [f] in [0, 1]. */
    fun interpolate(a: LatLng, b: LatLng, f: Double): LatLng {
        if (f <= 0.0) return a
        if (f >= 1.0) return b
        val p1 = a.lat.rad(); val l1 = a.lng.rad()
        val p2 = b.lat.rad(); val l2 = b.lng.rad()
        val delta = distance(a, b) / EARTH_RADIUS_M
        if (delta < 1e-12) return a
        val sa = sin((1 - f) * delta) / sin(delta)
        val sb = sin(f * delta) / sin(delta)
        val x = sa * cos(p1) * cos(l1) + sb * cos(p2) * cos(l2)
        val y = sa * cos(p1) * sin(l1) + sb * cos(p2) * sin(l2)
        val z = sa * sin(p1) + sb * sin(p2)
        return LatLng(atan2(z, sqrt(x * x + y * y)).deg(), atan2(y, x).deg())
    }

    fun normalizeBearing(b: Double): Double = ((b % 360.0) + 360.0) % 360.0

    fun normalizeLng(l: Double): Double = ((l + 540.0) % 360.0) - 180.0

    /** Signed smallest difference to - from, in (-180, 180]. */
    fun bearingDelta(from: Double, to: Double): Double {
        var d = normalizeBearing(to) - normalizeBearing(from)
        if (d > 180) d -= 360
        if (d <= -180) d += 360
        return d
    }

    fun isClose(a: LatLng, b: LatLng, meters: Double = 0.01) = abs(distance(a, b)) <= meters
}
