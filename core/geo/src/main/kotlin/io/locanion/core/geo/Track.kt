package io.locanion.core.geo

/** A polyline with cumulative arc lengths for constant-time-ish position sampling. */
class Track(points: List<LatLng>) {
    val points: List<LatLng> = points.fold(mutableListOf()) { acc, p ->
        if (acc.isEmpty() || Geo.distance(acc.last(), p) > 0.001) acc.add(p)
        acc
    }
    val cumulative: DoubleArray = DoubleArray(this.points.size).also { arr ->
        for (i in 1 until this.points.size) arr[i] = arr[i - 1] + Geo.distance(this.points[i - 1], this.points[i])
    }
    val length: Double get() = if (cumulative.isEmpty()) 0.0 else cumulative.last()
    val isEmpty: Boolean get() = points.isEmpty()

    data class Sample(val point: LatLng, val bearing: Double, val segment: Int)

    fun sample(distance: Double): Sample {
        require(points.isNotEmpty()) { "empty track" }
        if (points.size == 1) return Sample(points[0], 0.0, 0)
        val d = distance.coerceIn(0.0, length)
        var lo = 0
        var hi = cumulative.size - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (cumulative[mid] <= d) lo = mid else hi = mid
        }
        val segLen = cumulative[hi] - cumulative[lo]
        val f = if (segLen <= 0) 0.0 else (d - cumulative[lo]) / segLen
        val a = points[lo]
        val b = points[hi]
        return Sample(Geo.interpolate(a, b, f), Geo.bearing(a, b), lo)
    }

    /** Distance along the track of the vertex nearest to [p]; used to resume or seek. */
    fun nearestDistance(p: LatLng): Double {
        var best = Double.MAX_VALUE
        var at = 0.0
        points.forEachIndexed { i, q ->
            val d = Geo.distance(p, q)
            if (d < best) { best = d; at = cumulative[i] }
        }
        return at
    }

    companion object {
        fun closed(points: List<LatLng>): Track =
            if (points.size > 2 && points.first() != points.last()) Track(points + points.first()) else Track(points)
    }
}
