package io.locanion.core.geo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Offline WGS-84 / GCJ-02 / BD-09 conversion.
 * Forward transforms use the standard published formulas; inverse transforms are refined
 * iteratively so a round trip converges to well below a millimetre.
 */
object CoordConverter {
    private const val A = 6378245.0
    private const val EE = 0.00669342162296594323
    private const val X_PI = PI * 3000.0 / 180.0
    private const val EPS = 1e-12
    private const val MAX_ITER = 30

    fun outOfChina(lat: Double, lng: Double): Boolean =
        lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271

    fun convert(p: LatLng, from: CoordSystem, to: CoordSystem): LatLng {
        if (from == to) return p
        val wgs = when (from) {
            CoordSystem.WGS84 -> p
            CoordSystem.GCJ02 -> gcjToWgs(p)
            CoordSystem.BD09 -> gcjToWgs(bdToGcj(p))
        }
        return when (to) {
            CoordSystem.WGS84 -> wgs
            CoordSystem.GCJ02 -> wgsToGcj(wgs)
            CoordSystem.BD09 -> gcjToBd(wgsToGcj(wgs))
        }
    }

    fun toWgs(p: LatLng, from: CoordSystem): LatLng = convert(p, from, CoordSystem.WGS84)
    fun fromWgs(p: LatLng, to: CoordSystem): LatLng = convert(p, CoordSystem.WGS84, to)

    fun wgsToGcj(p: LatLng): LatLng {
        if (outOfChina(p.lat, p.lng)) return p
        var dLat = transformLat(p.lng - 105.0, p.lat - 35.0)
        var dLng = transformLng(p.lng - 105.0, p.lat - 35.0)
        val radLat = p.lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI)
        dLng = (dLng * 180.0) / (A / sqrtMagic * cos(radLat) * PI)
        return LatLng(p.lat + dLat, p.lng + dLng)
    }

    fun gcjToWgs(p: LatLng): LatLng {
        if (outOfChina(p.lat, p.lng)) return p
        var lat = p.lat
        var lng = p.lng
        repeat(MAX_ITER) {
            val g = wgsToGcj(LatLng(lat, lng))
            val dLat = g.lat - p.lat
            val dLng = g.lng - p.lng
            lat -= dLat
            lng -= dLng
            if (abs(dLat) < EPS && abs(dLng) < EPS) return LatLng(lat, lng)
        }
        return LatLng(lat, lng)
    }

    fun gcjToBd(p: LatLng): LatLng {
        val x = p.lng
        val y = p.lat
        val z = sqrt(x * x + y * y) + 0.00002 * sin(y * X_PI)
        val theta = atan2(y, x) + 0.000003 * cos(x * X_PI)
        return LatLng(z * sin(theta) + 0.006, z * cos(theta) + 0.0065)
    }

    fun bdToGcj(p: LatLng): LatLng {
        val x = p.lng - 0.0065
        val y = p.lat - 0.006
        val z = sqrt(x * x + y * y) - 0.00002 * sin(y * X_PI)
        val theta = atan2(y, x) - 0.000003 * cos(x * X_PI)
        var lat = z * sin(theta)
        var lng = z * cos(theta)
        repeat(MAX_ITER) {
            val b = gcjToBd(LatLng(lat, lng))
            val dLat = b.lat - p.lat
            val dLng = b.lng - p.lng
            lat -= dLat
            lng -= dLng
            if (abs(dLat) < EPS && abs(dLng) < EPS) return LatLng(lat, lng)
        }
        return LatLng(lat, lng)
    }

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLng(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }
}
