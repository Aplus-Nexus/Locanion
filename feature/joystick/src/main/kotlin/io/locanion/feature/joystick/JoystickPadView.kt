package io.locanion.feature.joystick

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

/** Analog stick. Reports x (east+) / y (north+) in [-1, 1]; a 12% dead zone filters touch noise. */
class JoystickPadView(context: Context) : View(context) {
    var onStick: ((Double, Double) -> Unit)? = null
    var onRelease: (() -> Unit)? = null
    var locked = false
        set(v) { field = v; invalidate() }
    var accent = 0xFF4FC3F7.toInt()
        set(v) { field = v; knobPaint.color = v; invalidate() }

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = 0x66FFFFFF }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x88FFFFFF.toInt(); textAlign = Paint.Align.CENTER }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    private var kx = 0f
    private var ky = 0f
    private var lastHaptic = false

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = min(cx, cy) - 4f
        canvas.drawCircle(cx, cy, r, basePaint)
        canvas.drawCircle(cx, cy, r, ringPaint)
        if (locked) canvas.drawCircle(cx, cy, r * 0.12f + 6f, ringPaint)
        tickPaint.textSize = r * 0.2f
        canvas.drawText("N", cx, cy - r + tickPaint.textSize * 1.05f, tickPaint)
        canvas.drawCircle(cx + kx * r * 0.62f, cy + ky * r * 0.62f, r * 0.36f, knobPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val cx = width / 2f; val cy = height / 2f
        val r = (min(cx, cy) - 4f) * 0.62f
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                var dx = (e.x - cx) / r; var dy = (e.y - cy) / r
                val m = hypot(dx, dy)
                if (m > 1f) { dx /= m; dy /= m }
                kx = dx; ky = dy
                val active = hypot(dx, dy) > 0.12f
                if (active != lastHaptic) { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); lastHaptic = active }
                if (active) onStick?.invoke(dx.toDouble(), -dy.toDouble()) else onStick?.invoke(0.0, 0.0)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                lastHaptic = false
                if (!locked) { kx = 0f; ky = 0f; onStick?.invoke(0.0, 0.0) }
                onRelease?.invoke()
                invalidate()
            }
        }
        return true
    }

    fun center() { kx = 0f; ky = 0f; invalidate() }
}
