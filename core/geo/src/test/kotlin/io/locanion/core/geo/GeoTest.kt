package io.locanion.core.geo

import org.junit.Assert.assertEquals
import org.junit.Test

class GeoTest {
    @Test fun distanceBeijingShanghai() {
        val d = Geo.distance(LatLng(39.9042, 116.4074), LatLng(31.2304, 121.4737))
        assertEquals(1_067_000.0, d, 3_000.0)
    }

    @Test fun oneDegreeLatitude() {
        assertEquals(111_195.0, Geo.distance(LatLng(0.0, 0.0), LatLng(1.0, 0.0)), 1.0)
    }

    @Test fun cardinalBearings() {
        val o = LatLng(30.0, 120.0)
        assertEquals(0.0, Geo.bearing(o, LatLng(31.0, 120.0)), 1e-9)
        assertEquals(180.0, Geo.bearing(o, LatLng(29.0, 120.0)), 1e-9)
        assertEquals(90.0, Geo.bearing(o, LatLng(30.0, 120.001)), 0.01)
        assertEquals(270.0, Geo.bearing(o, LatLng(30.0, 119.999)), 0.01)
    }

    @Test fun destinationInvertsDistanceAndBearing() {
        val o = LatLng(22.5431, 114.0579)
        for (b in listOf(0.0, 37.5, 90.0, 181.0, 300.0)) {
            val p = Geo.destination(o, b, 1234.5)
            assertEquals(1234.5, Geo.distance(o, p), 1e-6)
            assertEquals(b, Geo.bearing(o, p), 1e-6)
        }
    }

    @Test fun interpolateMidpoint() {
        val a = LatLng(30.0, 120.0)
        val b = LatLng(30.01, 120.02)
        val m = Geo.interpolate(a, b, 0.5)
        assertEquals(Geo.distance(a, m), Geo.distance(m, b), 1e-6)
        assertEquals(Geo.distance(a, b), Geo.distance(a, m) * 2, 1e-6)
    }

    @Test fun bearingDeltaWraps() {
        assertEquals(20.0, Geo.bearingDelta(350.0, 10.0), 1e-9)
        assertEquals(-20.0, Geo.bearingDelta(10.0, 350.0), 1e-9)
    }

    @Test fun trackSampling() {
        val t = Track(listOf(LatLng(30.0, 120.0), LatLng(30.001, 120.0), LatLng(30.001, 120.001)))
        assertEquals(t.cumulative[1] + Geo.distance(t.points[1], t.points[2]), t.length, 1e-9)
        val s = t.sample(t.cumulative[1] / 2)
        assertEquals(0, s.segment)
        assertEquals(0.0, s.bearing, 1e-9)
        val end = t.sample(t.length + 100)
        assertEquals(0.0, Geo.distance(end.point, t.points.last()), 1e-6)
        assertEquals(4, Track.closed(t.points).points.size)
    }
}
