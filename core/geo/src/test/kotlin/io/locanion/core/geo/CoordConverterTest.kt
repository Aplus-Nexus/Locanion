package io.locanion.core.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CoordConverterTest {
    private val tol = 1e-8

    @Test fun wgsToGcjMatchesReference() {
        // Reference values from the widely used coordtransform library.
        val g = CoordConverter.wgsToGcj(LatLng(39.915, 116.404))
        assertEquals(39.91640428150164, g.lat, tol)
        assertEquals(116.41024449916938, g.lng, tol)
    }

    @Test fun gcjToBdMatchesReference() {
        val b = CoordConverter.gcjToBd(LatLng(39.915, 116.404))
        assertEquals(39.92133699351021, b.lat, tol)
        assertEquals(116.41036949371029, b.lng, tol)
    }

    @Test fun offsetMagnitudeIsHundredsOfMeters() {
        val w = LatLng(31.230416, 121.473701)
        val d = Geo.distance(w, CoordConverter.wgsToGcj(w))
        assertTrue("offset $d", d in 300.0..700.0)
    }

    @Test fun roundTripsAreSubMillimetre() {
        val rnd = Random(42)
        var worst = 0.0
        repeat(5000) {
            val p = LatLng(rnd.nextDouble(18.0, 53.0), rnd.nextDouble(74.0, 134.0))
            for (sys in CoordSystem.entries) {
                val back = CoordConverter.toWgs(CoordConverter.fromWgs(p, sys), sys)
                worst = maxOf(worst, Geo.distance(p, back))
            }
            val viaBd = CoordConverter.convert(CoordConverter.convert(p, CoordSystem.GCJ02, CoordSystem.BD09), CoordSystem.BD09, CoordSystem.GCJ02)
            worst = maxOf(worst, Geo.distance(p, viaBd))
        }
        println("worst round-trip error = %.3e m".format(worst))
        assertTrue("worst=$worst m", worst < 1e-3)
    }

    @Test fun outsideChinaIsIdentity() {
        val tokyo = LatLng(35.6812, 139.7671)
        assertEquals(tokyo, CoordConverter.wgsToGcj(tokyo))
        assertEquals(tokyo, CoordConverter.gcjToWgs(tokyo))
    }
}
