package io.locanion.core.geo

/** Immutable geographic point in decimal degrees. The coordinate system is implied by context. */
data class LatLng(val lat: Double, val lng: Double) {
    val isValid: Boolean
        get() = lat in -90.0..90.0 && lng in -180.0..180.0 && !lat.isNaN() && !lng.isNaN()

    override fun toString(): String = "%.6f, %.6f".format(java.util.Locale.US, lat, lng)
}

enum class CoordSystem(val label: String) {
    WGS84("WGS-84"),
    GCJ02("GCJ-02"),
    BD09("BD-09");
}
