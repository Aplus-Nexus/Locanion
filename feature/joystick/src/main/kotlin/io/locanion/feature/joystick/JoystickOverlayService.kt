package io.locanion.feature.joystick

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import io.locanion.core.database.LocanionData
import io.locanion.core.engine.MockController
import io.locanion.core.engine.MockMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/** Floating joystick window. Pure Views keep the overlay cheap and independent of any Activity. */
class JoystickOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var wm: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var root: FrameLayout
    private lateinit var panel: LinearLayout
    private lateinit var bubble: TextView
    private lateinit var pad: JoystickPadView
    private lateinit var coords: TextView
    private lateinit var lockBtn: TextView
    private val speedBtns = mutableListOf<Pair<Double, TextView>>()
    private var speed = 1.4
    private var collapsed = false

    private val accent = 0xFF4FC3F7.toInt()
    private val levels = listOf(1.4 to "走", 2.8 to "跑", 4.5 to "骑", 16.7 to "车")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        buildViews()
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12); y = resources.displayMetrics.heightPixels / 2
        }
        wm.addView(root, params)
        JoystickOverlay._visible.value = true

        val data = LocanionData.get(this)
        scope.launch {
            val s = data.settings.current()
            speed = s.joystickSpeed
            MockController.setJoystickSpeed(speed)
            refreshSpeed()
            val st = MockController.state.value
            if (!st.running || st.mode != MockMode.JOYSTICK) {
                if (!st.running || st.mode == MockMode.STATIC || st.mode == MockMode.IDLE)
                    MockController.startJoystick(this@JoystickOverlayService, st.target ?: s.lastPoint)
            }
        }
        scope.launch {
            MockController.state.collectLatest { st ->
                coords.text = st.target?.let { "%.6f\n%.6f".format(Locale.US, it.lat, it.lng) } ?: "—"
                val color = if (st.running) accent else 0xFFFF8A65.toInt()
                pad.accent = color
                (bubble.background as GradientDrawable).setColor(if (st.running) 0xEE1E88E5.toInt() else 0xEE5D4037.toInt())
            }
        }
    }

    override fun onDestroy() {
        MockController.setStick(0.0, 0.0)
        scope.cancel()
        runCatching { wm.removeView(root) }
        JoystickOverlay._visible.value = false
        super.onDestroy()
    }

    private fun ensureEngine() {
        val st = MockController.state.value
        if (!st.running) {
            scope.launch {
                MockController.startJoystick(this@JoystickOverlayService, st.target ?: LocanionData.get(this@JoystickOverlayService).settings.current().lastPoint)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildViews() {
        root = FrameLayout(this)
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(0xE6202124.toInt(), dp(20).toFloat())
            setPadding(dp(10), dp(6), dp(10), dp(10))
            minimumWidth = dp(196)
        }

        // Header: drag handle with live coordinates, collapse, close.
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        coords = TextView(this).apply {
            setTextColor(0xFFE0E0E0.toInt()); textSize = 11f; typeface = Typeface.MONOSPACE
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        header.addView(coords, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(iconText("–") { setCollapsed(true) })
        header.addView(iconText("✕") { stopSelf() })
        attachDrag(header)
        attachDrag(coords)
        panel.addView(header)

        pad = JoystickPadView(this).apply {
            onStick = { x, y ->
                ensureEngine()
                MockController.setStick(x, y)
            }
        }
        panel.addView(pad, LinearLayout.LayoutParams(dp(150), dp(150)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(4) })

        // Step nudges (5 m) for precise placement.
        val steps = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf("←" to 270.0, "↑" to 0.0, "↓" to 180.0, "→" to 90.0).forEach { (t, b) ->
            steps.addView(chip(t) { ensureEngine(); MockController.nudge(b, 5.0) })
        }
        panel.addView(steps, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })

        val speedRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        levels.forEach { (v, label) ->
            val b = chip(label) { setSpeed(v) }
            speedBtns += v to b
            speedRow.addView(b)
        }
        lockBtn = chip("⟳") { toggleLock() }
        speedRow.addView(lockBtn)
        panel.addView(speedRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })

        bubble = TextView(this).apply {
            text = "◎"; textSize = 22f; gravity = Gravity.CENTER; setTextColor(0xFFFFFFFF.toInt())
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xEE1E88E5.toInt()) }
            visibility = View.GONE
        }
        attachDrag(bubble) { setCollapsed(false) }

        root.addView(panel)
        root.addView(bubble, FrameLayout.LayoutParams(dp(52), dp(52)))
        refreshSpeed()
    }

    private fun setCollapsed(c: Boolean) {
        collapsed = c
        panel.visibility = if (c) View.GONE else View.VISIBLE
        bubble.visibility = if (c) View.VISIBLE else View.GONE
        if (c && !pad.locked) MockController.setStick(0.0, 0.0)
    }

    private fun toggleLock() {
        pad.locked = !pad.locked
        if (!pad.locked) { pad.center(); MockController.setStick(0.0, 0.0) }
        lockBtn.background = rounded(if (pad.locked) accent else 0x33FFFFFF, dp(14).toFloat())
    }

    private fun setSpeed(v: Double) {
        speed = v
        MockController.setJoystickSpeed(v)
        refreshSpeed()
        scope.launch { LocanionData.get(this@JoystickOverlayService).settings.update { it.copy(joystickSpeed = v) } }
    }

    private fun refreshSpeed() {
        speedBtns.forEach { (v, b) -> b.background = rounded(if (abs(v - speed) < 0.01) accent else 0x33FFFFFF, dp(14).toFloat()) }
    }

    private fun chip(text: String, onClick: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 14f; gravity = Gravity.CENTER; setTextColor(0xFFFFFFFF.toInt())
        background = rounded(0x33FFFFFF, dp(14).toFloat())
        layoutParams = LinearLayout.LayoutParams(0, dp(30), 1f).apply { marginStart = dp(2); marginEnd = dp(2) }
        setOnClickListener { performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); onClick() }
    }

    private fun iconText(text: String, onClick: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 16f; gravity = Gravity.CENTER; setTextColor(0xFFBDBDBD.toInt())
        layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
        setOnClickListener { onClick() }
    }

    /** Drags the whole window; a touch that barely moves counts as a click. */
    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag(v: View, onClick: (() -> Unit)? = null) {
        var sx = 0f; var sy = 0f; var px = 0; var py = 0; var moved = false
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; px = params.x; py = params.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx; val dy = e.rawY - sy
                    if (abs(dx) + abs(dy) > dp(6)) moved = true
                    if (moved) {
                        params.x = (px + dx).toInt(); params.y = (py + dy).toInt()
                        runCatching { wm.updateViewLayout(root, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved) onClick?.invoke(); true }
                else -> true
            }
        }
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
