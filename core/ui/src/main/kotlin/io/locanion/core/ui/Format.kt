package io.locanion.core.ui

import io.locanion.core.geo.CoordConverter
import io.locanion.core.geo.CoordSystem
import io.locanion.core.geo.LatLng
import java.util.Locale

object Fmt {
    fun coord(p: LatLng?, digits: Int = 6) = p?.let { "%.${digits}f, %.${digits}f".format(Locale.US, it.lat, it.lng) } ?: "—"
    fun coordIn(p: LatLng?, sys: CoordSystem) = coord(p?.let { CoordConverter.fromWgs(it, sys) })
    fun meters(m: Double): String = when {
        m < 0 -> "—"
        m < 10 -> "%.2f m".format(Locale.US, m)
        m < 1000 -> "%.1f m".format(Locale.US, m)
        else -> "%.2f km".format(Locale.US, m / 1000)
    }
    fun duration(seconds: Double): String {
        if (seconds.isNaN() || seconds.isInfinite() || seconds < 0) return "—"
        val s = seconds.toLong()
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }
    fun speedKmh(mps: Double) = "%.1f km/h".format(Locale.US, mps * 3.6)
}
