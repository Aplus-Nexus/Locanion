package io.locanion.core.engine

import io.locanion.core.geo.Geo
import io.locanion.core.geo.LatLng
import io.locanion.core.geo.Track
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class EndBehavior { HOLD, PING_PONG, LOOP }

enum class MockMode { IDLE, STATIC, ROUTE, JOYSTICK }

/** One computed position for the current tick, before conversion into platform Location objects. */
data class Fix(
    val point: LatLng,
    val altitude: Double,
    val accuracy: Float,
    val speed: Float,
    val bearing: Float,
)

/**
 * Deterministic motion model, independent from Android so it can be unit tested.
 * All coordinates are WGS-84. Time is supplied in milliseconds from a monotonic clock.
 */
class MotionModel(private val random: Random = Random.Default) {
    var mode = MockMode.IDLE; private set
    var position: LatLng? = null; private set
    var altitude = 50.0
    var accuracy = 1.5f
    var jitter = false
    var paused = false

    // Route state
    var track: Track? = null; private set
    var routeSpeed = 1.4; private set
    var endBehavior = EndBehavior.HOLD; private set
    var distanceAlong = 0.0; private set
    private var direction = 1
    var arrived = false; private set

    // Joystick state: unit-ish vector (x east, y north) and magnitude 0..1
    private var stickX = 0.0
    private var stickY = 0.0
    var joystickSpeed = 1.4

    private var bearing = 0.0
    private var speed = 0.0
    private var lastMs = -1L
    private var speedFactor = 1.0

    fun setStatic(p: LatLng) {
        mode = MockMode.STATIC
        position = p
        track = null
        speed = 0.0
        bearing = 0.0
        paused = false
    }

    fun setRoute(points: List<LatLng>, speedMps: Double, end: EndBehavior, startFraction: Double = 0.0) {
        require(points.size >= 2) { "路线至少需要两个点" }
        val t = if (end == EndBehavior.LOOP) Track.closed(points) else Track(points)
        track = t
        routeSpeed = speedMps
        endBehavior = end
        distanceAlong = t.length * startFraction.coerceIn(0.0, 1.0)
        direction = 1
        arrived = false
        paused = false
        mode = MockMode.ROUTE
        val s = t.sample(distanceAlong)
        position = s.point
        bearing = s.bearing
    }

    fun setRouteSpeed(mps: Double) { routeSpeed = max(0.0, mps) }

    fun seek(fraction: Double) {
        val t = track ?: return
        distanceAlong = t.length * fraction.coerceIn(0.0, 1.0)
        arrived = false
        position = t.sample(distanceAlong).point
    }

    fun startJoystick() {
        if (position == null) return
        mode = MockMode.JOYSTICK
        track = null
        paused = false
    }

    /** x: east (+) / west (-), y: north (+) / south (-), each in [-1, 1]. */
    fun setStick(x: Double, y: Double) {
        val m = hypot(x, y)
        if (m > 1) { stickX = x / m; stickY = y / m } else { stickX = x; stickY = y }
    }

    fun nudge(bearingDeg: Double, meters: Double) {
        val p = position ?: return
        position = Geo.destination(p, bearingDeg, meters)
        if (mode == MockMode.STATIC || mode == MockMode.IDLE) mode = MockMode.STATIC
    }

    fun moveTo(p: LatLng) {
        position = p
        if (mode == MockMode.IDLE) mode = MockMode.STATIC
    }

    val routeProgress: Double get() = track?.let { if (it.length > 0) distanceAlong / it.length else 0.0 } ?: 0.0
    val routeLength: Double get() = track?.length ?: 0.0
    val routeRemaining: Double
        get() = track?.let { t ->
            when {
                endBehavior == EndBehavior.HOLD -> t.length - distanceAlong
                direction > 0 -> t.length - distanceAlong
                else -> distanceAlong
            }
        } ?: 0.0

    fun step(nowMs: Long): Fix? {
        val p0 = position ?: return null
        val dt = if (lastMs < 0) 0.0 else ((nowMs - lastMs).coerceIn(0, 5_000)) / 1000.0
        lastMs = nowMs
        when (mode) {
            MockMode.IDLE, MockMode.STATIC -> { speed = 0.0; bearing = 0.0 }
            MockMode.ROUTE -> stepRoute(dt)
            MockMode.JOYSTICK -> stepJoystick(p0, dt)
        }
        var out = position!!
        var acc = accuracy
        if (jitter) {
            val sigma = min(accuracy.toDouble(), 3.0) * 0.35
            out = Geo.destination(out, random.nextDouble(0.0, 360.0), abs(gaussian()) * sigma)
            acc = (accuracy * (0.85 + random.nextDouble() * 0.3)).toFloat()
        }
        return Fix(out, altitude, acc, speed.toFloat(), Geo.normalizeBearing(bearing).toFloat())
    }

    private fun stepRoute(dt: Double) {
        val t = track ?: return
        if (paused || arrived || t.length <= 0.0) {
            speed = 0.0
            return
        }
        if (jitter) speedFactor = (speedFactor + gaussian() * 0.02).coerceIn(0.9, 1.1) else speedFactor = 1.0
        val v = routeSpeed * speedFactor
        var d = distanceAlong + v * dt * direction
        when (endBehavior) {
            EndBehavior.HOLD -> if (d >= t.length) { d = t.length; arrived = true }
            EndBehavior.LOOP -> { d %= t.length; if (d < 0) d += t.length }
            EndBehavior.PING_PONG -> {
                if (d >= t.length) { d = 2 * t.length - d; direction = -1 }
                if (d <= 0) { d = -d; direction = 1 }
                d = d.coerceIn(0.0, t.length)
            }
        }
        distanceAlong = d
        val s = t.sample(d)
        position = s.point
        speed = if (arrived) 0.0 else v
        if (arrived) return
        // Look-ahead heading rounds corners instead of snapping between segment bearings.
        val look = max(3.0, v * 1.5)
        val aheadD = d + look * direction
        val ahead = when (endBehavior) {
            EndBehavior.LOOP -> t.sample(((aheadD % t.length) + t.length) % t.length).point
            else -> t.sample(aheadD.coerceIn(0.0, t.length)).point
        }
        val target = if (Geo.distance(s.point, ahead) > 0.05) Geo.bearing(s.point, ahead)
        else if (direction > 0) s.bearing else Geo.normalizeBearing(s.bearing + 180)
        bearing = turnTowards(bearing, target, dt)
    }

    private fun stepJoystick(p0: LatLng, dt: Double) {
        val m = hypot(stickX, stickY)
        if (m < 0.05 || paused) { speed = 0.0; return }
        val heading = Geo.normalizeBearing(Math.toDegrees(atan2(stickX, stickY)))
        speed = joystickSpeed * m
        bearing = heading
        position = Geo.destination(p0, heading, speed * dt)
    }

    private fun turnTowards(current: Double, target: Double, dt: Double): Double {
        if (dt <= 0) return target
        val maxTurn = 180.0 * dt // deg per second
        val delta = Geo.bearingDelta(current, target)
        return Geo.normalizeBearing(current + delta.coerceIn(-maxTurn, maxTurn))
    }

    private fun gaussian(): Double {
        // Box–Muller
        val u = 1.0 - random.nextDouble()
        val v = random.nextDouble()
        return kotlin.math.sqrt(-2.0 * kotlin.math.ln(u)) * kotlin.math.cos(2 * Math.PI * v)
    }

    fun reset() {
        mode = MockMode.IDLE
        track = null
        lastMs = -1
        speed = 0.0
        paused = false
        arrived = false
    }
}
