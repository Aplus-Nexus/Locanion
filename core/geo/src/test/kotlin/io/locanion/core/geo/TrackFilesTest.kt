package io.locanion.core.geo

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackFilesTest {
    private val gpx = """<?xml version="1.0"?>
        <gpx version="1.1" creator="t" xmlns="http://www.topografix.com/GPX/1/1">
          <trk><name>西湖</name><trkseg>
            <trkpt lat="30.2590" lon="120.1300"><ele>12.5</ele></trkpt>
            <trkpt lat="30.2600" lon="120.1310"></trkpt>
            <trkpt lat="30.2610" lon="120.1320"><ele>15</ele></trkpt>
          </trkseg></trk>
        </gpx>"""

    @Test fun parseGpxTrack() {
        val t = TrackFiles.parse(gpx)
        assertEquals("西湖", t.name)
        assertEquals(3, t.points.size)
        assertEquals(30.259, t.points[0].lat, 1e-9)
        assertEquals(120.13, t.points[0].lng, 1e-9)
        assertEquals(12.5, t.points[0].ele!!, 1e-9)
        assertEquals(null, t.points[1].ele)
    }

    @Test fun parseGpxRouteFallback() {
        val t = TrackFiles.parse("""<gpx><rte><rtept lat="1" lon="2"/><rtept lat="3" lon="4"/></rte></gpx>""")
        assertEquals(2, t.points.size)
    }

    @Test fun parseKml() {
        val kml = """<kml xmlns="http://www.opengis.net/kml/2.2"><Document><Placemark><name>r</name>
            <LineString><coordinates>120.13,30.259,10 120.131,30.26,0
            120.132,30.261</coordinates></LineString></Placemark></Document></kml>"""
        val t = TrackFiles.parse(kml)
        assertEquals(3, t.points.size)
        assertEquals(30.26, t.points[1].lat, 1e-9)
        assertEquals(120.131, t.points[1].lng, 1e-9)
    }

    @Test fun gpxAndKmlRoundTrip() {
        val src = TrackFiles.parse(gpx).points
        val g = TrackFiles.parse(TrackFiles.toGpx("a&b", src))
        assertEquals("a&b", g.name)
        assertEquals(src.map { it.latLng() }, g.points.map { it.latLng() })
        val k = TrackFiles.parse(TrackFiles.toKml("k", src))
        assertEquals(src.size, k.points.size)
        src.zip(k.points).forEach { (a, b) -> assertEquals(0.0, Geo.distance(a.latLng(), b.latLng()), 0.02) }
    }
}
