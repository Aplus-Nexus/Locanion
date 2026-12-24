package io.locanion.core.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordinateParserTest {
    private fun assertPoint(lat: Double, lng: Double, r: CoordinateParser.Result?) {
        requireNotNull(r)
        assertEquals(lat, r.point.lat, 1e-7)
        assertEquals(lng, r.point.lng, 1e-7)
    }

    @Test fun decimalVariants() {
        assertPoint(31.230416, 121.473701, CoordinateParser.parse("31.230416, 121.473701"))
        assertPoint(31.230416, 121.473701, CoordinateParser.parse("31.230416 121.473701"))
        assertPoint(31.230416, 121.473701, CoordinateParser.parse("31.230416\n121.473701"))
        assertPoint(31.230416, 121.473701, CoordinateParser.parse("31.230416，121.473701"))
        assertPoint(-33.8688, 151.2093, CoordinateParser.parse("-33.8688,151.2093"))
        assertPoint(39.9, 116.4, CoordinateParser.parse("geo:39.9,116.4?z=15"))
    }

    @Test fun autoSwapWhenLngFirstIsUnambiguous() {
        val r = CoordinateParser.parse("121.473701, 31.230416")!!
        assertTrue(r.autoSwapped)
        assertPoint(31.230416, 121.473701, r)
    }

    @Test fun suspectSwapForChinaRanges() {
        val r = CoordinateParser.parse("80.5, 40.1")!!
        assertTrue(r.suspectSwapped)
        assertFalse(CoordinateParser.parse("31.2, 121.4")!!.suspectSwapped)
    }

    @Test fun dms() {
        assertPoint(31.0 + 13.0 / 60 + 49.5 / 3600, 121.0 + 28.0 / 60 + 25.3 / 3600,
            CoordinateParser.parse("31°13'49.5\"N 121°28'25.3\"E"))
        assertPoint(-(33.0 + 52.0 / 60), 151.0 + 12.0 / 60, CoordinateParser.parse("S 33°52′ E 151°12′"))
        assertPoint(39.0 + 54.0 / 60 + 27.0 / 3600, 116.0 + 23.0 / 60 + 50.0 / 3600,
            CoordinateParser.parse("北纬39度54分27秒 东经116度23分50秒").also { println(it) })
        assertPoint(39.5, 116.25, CoordinateParser.parse("116°15'E, 39°30'N"))
    }

    @Test fun garbage() {
        assertNull(CoordinateParser.parse(""))
        assertNull(CoordinateParser.parse("hello"))
        assertNull(CoordinateParser.parse("200, 300"))
    }

    @Test fun formatDmsRoundTrip() {
        val p = LatLng(31.230416, 121.473701)
        val r = CoordinateParser.parse(CoordinateParser.formatDms(p))!!
        assertEquals(p.lat, r.point.lat, 2e-6)
        assertEquals(p.lng, r.point.lng, 2e-6)
    }
}
