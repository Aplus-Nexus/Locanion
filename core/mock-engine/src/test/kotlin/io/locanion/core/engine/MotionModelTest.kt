package io.locanion.core.engine

import io.locanion.core.geo.Geo
import io.locanion.core.geo.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionModelTest {
    private val a = LatLng(30.0, 120.0)
    private val b = Geo.destination(a, 90.0, 100.0)
    private val c = Geo.destination(b, 0.0, 100.0)

    @Test fun staticIsExactAndStill() {
        val m = MotionModel()
        m.setStatic(a)
        repeat(10) { i ->
            val f = m.step(i * 500L)!!
            assertEquals(a, f.point)
            assertEquals(0f, f.speed)
            assertEquals(0f, f.bearing)
        }
    }

    @Test fun routeAdvancesAtConfiguredSpeedAndHoldsAtEnd() {
        val m = MotionModel()
        m.setRoute(listOf(a, b, c), 10.0, EndBehavior.HOLD)
        m.step(0)
        val f = m.step(5_000)!!
        assertEquals(50.0, Geo.distance(a, f.point), 0.01)
        assertEquals(10f, f.speed, 1e-4f)
        var t = 5_000L
        repeat(100) { t += 1_000; m.step(t) }
        val end = m.step(t + 1000)!!
        assertTrue(m.arrived)
        assertEquals(0.0, Geo.distance(end.point, c), 0.01)
        assertEquals(0f, end.speed)
    }

    @Test fun bearingTurnsSmoothly() {
        val m = MotionModel()
        m.setRoute(listOf(a, b, c), 5.0, EndBehavior.HOLD)
        var prev = m.step(0)!!.bearing
        var t = 0L
        repeat(100) {
            t += 200
            val f = m.step(t)!!
            assertTrue("jump ${prev}->${f.bearing}", kotlin.math.abs(Geo.bearingDelta(prev.toDouble(), f.bearing.toDouble())) <= 36.01)
            prev = f.bearing
        }
    }

    @Test fun pingPongReturns() {
        val m = MotionModel()
        m.setRoute(listOf(a, b), 10.0, EndBehavior.PING_PONG)
        m.step(0)
        m.step(15_000)
        assertEquals(50.0, m.distanceAlong, 0.01)
    }

    @Test fun loopWraps() {
        val m = MotionModel()
        m.setRoute(listOf(a, b, c), 10.0, EndBehavior.LOOP)
        val len = m.routeLength
        m.step(0)
        m.step(((len + 30) / 10 * 1000).toLong().coerceAtMost(5_000))
        assertTrue(m.distanceAlong < len)
    }

    @Test fun joystickMovesNorth() {
        val m = MotionModel()
        m.setStatic(a)
        m.startJoystick()
        m.joystickSpeed = 2.0
        m.setStick(0.0, 1.0)
        m.step(0)
        val f = m.step(1_000)!!
        assertEquals(2.0, Geo.distance(a, f.point), 1e-6)
        assertEquals(0.0, Geo.bearing(a, f.point), 1e-6)
    }
}
