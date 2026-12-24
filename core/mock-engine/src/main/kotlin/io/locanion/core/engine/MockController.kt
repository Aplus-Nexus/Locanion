package io.locanion.core.engine

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import io.locanion.core.geo.LatLng
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EngineState(
    val running: Boolean = false,
    val mode: MockMode = MockMode.IDLE,
    val paused: Boolean = false,
    /** Nominal (un-jittered) WGS-84 target the engine is injecting. */
    val target: LatLng? = null,
    val altitude: Double = 50.0,
    val accuracy: Float = 1.5f,
    val speed: Float = 0f,
    val bearing: Float = 0f,
    val routeProgress: Double = 0.0,
    val routeLength: Double = 0.0,
    val routeRemaining: Double = 0.0,
    val routeSpeed: Double = 0.0,
    val endBehavior: EndBehavior = EndBehavior.HOLD,
    val arrived: Boolean = false,
    val startedAt: Long = 0,
    val ticks: Long = 0,
    val recoveries: Int = 0,
    val providers: List<String> = emptyList(),
    val error: String? = null,
)

/**
 * Single entry point for UI, notification, tile and overlay. The motion model lives here (process
 * singleton) and the foreground service drives it, so commands apply instantly on the next tick.
 */
object MockController {
    internal val model = MotionModel()
    internal val lock = Any()

    private val _state = MutableStateFlow(EngineState())
    val state = _state.asStateFlow()

    internal fun publish(transform: (EngineState) -> EngineState) {
        _state.value = transform(_state.value)
    }

    fun startStatic(context: Context, point: LatLng, altitude: Double? = null, accuracy: Float? = null) {
        synchronized(lock) {
            model.setStatic(point)
            altitude?.let { model.altitude = it }
            accuracy?.let { model.accuracy = it }
        }
        ensureRunning(context)
    }

    /** Moves the current target without restarting (keeps route/joystick mode semantics simple: becomes static). */
    fun updatePoint(context: Context, point: LatLng, altitude: Double? = null, accuracy: Float? = null) =
        startStatic(context, point, altitude, accuracy)

    fun startRoute(context: Context, points: List<LatLng>, speedMps: Double, end: EndBehavior, startFraction: Double = 0.0, jitter: Boolean? = null) {
        synchronized(lock) {
            model.setRoute(points, speedMps, end, startFraction)
            jitter?.let { model.jitter = it }
        }
        ensureRunning(context)
    }

    fun startJoystick(context: Context, from: LatLng?) {
        synchronized(lock) {
            if (model.position == null && from != null) model.setStatic(from)
            model.startJoystick()
        }
        ensureRunning(context)
    }

    fun setStick(x: Double, y: Double) = synchronized(lock) {
        if (model.mode != MockMode.JOYSTICK) model.startJoystick()
        model.setStick(x, y)
    }

    fun setJoystickSpeed(mps: Double) = synchronized(lock) { model.joystickSpeed = mps }

    fun nudge(bearingDeg: Double, meters: Double) = synchronized(lock) { model.nudge(bearingDeg, meters) }

    fun setRouteSpeed(mps: Double) = synchronized(lock) { model.setRouteSpeed(mps) }

    fun seek(fraction: Double) = synchronized(lock) { model.seek(fraction) }

    fun setJitter(on: Boolean) = synchronized(lock) { model.jitter = on }

    fun setPaused(paused: Boolean) {
        synchronized(lock) { model.paused = paused }
        publish { it.copy(paused = paused) }
    }

    fun togglePause() = setPaused(!state.value.paused)

    fun stop(context: Context) {
        if (!state.value.running) return
        context.startService(Intent(context, MockLocationService::class.java).setAction(MockLocationService.ACTION_STOP))
    }

    private fun ensureRunning(context: Context) {
        publish { it.copy(error = null) }
        if (!state.value.running) {
            ContextCompat.startForegroundService(context, Intent(context, MockLocationService::class.java))
        }
    }
}
