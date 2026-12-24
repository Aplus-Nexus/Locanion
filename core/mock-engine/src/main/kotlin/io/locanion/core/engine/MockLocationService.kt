package io.locanion.core.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import io.locanion.core.database.LocanionData
import io.locanion.core.database.Settings
import io.locanion.core.geo.CoordConverter
import io.locanion.core.geo.LatLng
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.Locale

/**
 * Foreground service that keeps the process alive, holds a partial wake lock and drives the
 * injection loop at the configured interval.
 */
class MockLocationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var injector: TestProviderInjector
    private lateinit var data: LocanionData
    private var wakeLock: PowerManager.WakeLock? = null
    private var loop: Job? = null
    @Volatile private var settings = Settings()
    private var probeHeld = false
    private var stopping = false
    @Volatile private var wifiOn = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        injector = TestProviderInjector(this)
        data = LocanionData.get(this)
        createChannel()
        wifiOn = WifiGuard.isOn(this)
        scope.launch { WifiGuard.state(this@MockLocationService).collect { wifiOn = it; updateNotification() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { shutdown(); return START_NOT_STICKY }
            ACTION_TOGGLE_PAUSE -> { MockController.togglePause(); updateNotification(); return START_STICKY }
        }
        if (!goForeground()) return START_NOT_STICKY
        if (loop?.isActive != true) begin(restored = intent == null)
        return START_STICKY
    }

    private fun goForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
        true
    } catch (e: Exception) {
        Log.e(TestProviderInjector.TAG, "startForeground failed", e)
        MockController.publish { it.copy(running = false, error = "无法启动前台服务：${e.message}") }
        stopSelf()
        false
    }

    private fun begin(restored: Boolean) {
        settings = runBlocking { data.settings.current() }
        synchronized(MockController.lock) {
            val m = MockController.model
            if (m.position == null) {
                // Process was recreated by the system (START_STICKY): resume the last static point.
                val last = settings.lastPoint
                if (restored && settings.lastActive && last != null) {
                    m.setStatic(last)
                    m.altitude = settings.lastAltitude
                } else {
                    stopSelf(); return
                }
            }
            m.accuracy = if (m.accuracy <= 0f) settings.accuracy else m.accuracy
            m.jitter = settings.jitter
            m.joystickSpeed = settings.joystickSpeed
        }
        try {
            injector.setUp(injector.desiredProviders(settings.injectNetwork, settings.injectFused))
        } catch (e: TestProviderInjector.NotMockAppException) {
            fail("请先在开发者选项中将本应用设为「模拟位置信息应用」")
            return
        }
        acquireWakeLock()
        if (settings.backgroundProbe) { LocationProbe.threshold = settings.deviationThreshold.toDouble(); LocationProbe.acquire(this); probeHeld = true }
        MockController.publish {
            it.copy(running = true, startedAt = System.currentTimeMillis(), ticks = 0, recoveries = 0,
                providers = injector.providers, error = null)
        }
        scope.launch { data.settings.settings.collect { s -> onSettings(s) } }
        loop = scope.launch { runLoop() }
    }

    private fun onSettings(s: Settings) {
        val old = settings
        settings = s
        synchronized(MockController.lock) {
            MockController.model.jitter = s.jitter
            MockController.model.joystickSpeed = s.joystickSpeed
            if (old.accuracy != s.accuracy) MockController.model.accuracy = s.accuracy
        }
        LocationProbe.threshold = s.deviationThreshold.toDouble()
        if (old.injectNetwork != s.injectNetwork || old.injectFused != s.injectFused) {
            synchronized(MockController.lock) {
                runCatching {
                    injector.tearDown()
                    injector.setUp(injector.desiredProviders(s.injectNetwork, s.injectFused))
                }
            }
            MockController.publish { it.copy(providers = injector.providers) }
        }
        if (s.backgroundProbe && !probeHeld) { LocationProbe.acquire(this); probeHeld = true }
        if (!s.backgroundProbe && probeHeld) { LocationProbe.release(); probeHeld = false }
    }

    private suspend fun runLoop() {
        var next = SystemClock.elapsedRealtime()
        var lastHealth = 0L
        var lastNotify = 0L
        var lastPersist = 0L
        var persistedPoint: LatLng? = null
        while (scope.isActive && !stopping) {
            val now = SystemClock.elapsedRealtime()
            try {
                val snapshot = synchronized(MockController.lock) {
                    val m = MockController.model
                    val fix = m.step(now) ?: return
                    val recovered = injector.push(fix)
                    Snapshot(fix, m.position!!, m.mode, m.paused, m.routeProgress, m.routeLength, m.routeRemaining,
                        m.routeSpeed, m.endBehavior, m.arrived, m.altitude, recovered.size)
                }
                MockController.publish {
                    it.copy(
                        running = true, mode = snapshot.mode, paused = snapshot.paused, target = snapshot.target,
                        altitude = snapshot.altitude, accuracy = snapshot.fix.accuracy, speed = snapshot.fix.speed,
                        bearing = snapshot.fix.bearing, routeProgress = snapshot.progress, routeLength = snapshot.length,
                        routeRemaining = snapshot.remaining, routeSpeed = snapshot.routeSpeed,
                        endBehavior = snapshot.end, arrived = snapshot.arrived, ticks = it.ticks + 1,
                        recoveries = it.recoveries + snapshot.recovered,
                    )
                }
                if (now - lastHealth > 3_000) {
                    lastHealth = now
                    if (!MockPermission.isMockApp(this)) throw TestProviderInjector.NotMockAppException(SecurityException("app-op revoked"))
                    val fixed = synchronized(MockController.lock) { injector.ensureEnabled() }
                    if (fixed.isNotEmpty()) {
                        Log.w(TestProviderInjector.TAG, "re-enabled providers: $fixed")
                        MockController.publish { it.copy(recoveries = it.recoveries + fixed.size) }
                    }
                }
                if (now - lastNotify > 1_000) { lastNotify = now; updateNotification() }
                if (now - lastPersist > 10_000 && snapshot.target != persistedPoint) {
                    lastPersist = now
                    persistedPoint = snapshot.target
                    val alt = snapshot.altitude
                    data.settings.update { s -> s.copy(lastPoint = snapshot.target, lastAltitude = alt, lastActive = true) }
                }
            } catch (e: TestProviderInjector.NotMockAppException) {
                fail("模拟位置权限已被撤销，请重新授权")
                return
            } catch (e: Exception) {
                Log.e(TestProviderInjector.TAG, "tick failed", e)
                MockController.publish { it.copy(recoveries = it.recoveries + 1) }
                runCatching { synchronized(MockController.lock) { injector.setUp(injector.desiredProviders(settings.injectNetwork, settings.injectFused)) } }
            }
            val interval = settings.intervalMs.coerceIn(200, 2000)
            next += interval
            val wait = next - SystemClock.elapsedRealtime()
            if (wait < -interval) next = SystemClock.elapsedRealtime() // fell behind (deep doze): resync
            delay(wait.coerceAtLeast(0))
        }
    }

    private data class Snapshot(
        val fix: Fix, val target: LatLng, val mode: MockMode, val paused: Boolean, val progress: Double,
        val length: Double, val remaining: Double, val routeSpeed: Double, val end: EndBehavior,
        val arrived: Boolean, val altitude: Double, val recovered: Int,
    )

    private fun fail(message: String) {
        Log.e(TestProviderInjector.TAG, message)
        MockController.publish { it.copy(error = message) }
        getSystemService(NotificationManager::class.java).notify(
            ALERT_ID,
            NotificationCompat.Builder(this, CHANNEL_ALERT)
                .setSmallIcon(R.drawable.ic_stat_locanion)
                .setContentTitle("模拟定位已中断")
                .setContentText(message)
                .setContentIntent(openAppIntent())
                .setAutoCancel(true)
                .build()
        )
        shutdown(keepError = true)
    }

    private fun shutdown(keepError: Boolean = false) {
        if (stopping) return
        stopping = true
        loop?.cancel()
        synchronized(MockController.lock) {
            injector.tearDown()
            MockController.model.reset()
        }
        if (probeHeld) { LocationProbe.release(); probeHeld = false }
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        runBlocking { data.settings.update { it.copy(lastActive = false) } }
        MockController.publish {
            EngineState(error = if (keepError) it.error else null, target = it.target, altitude = it.altitude)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (!stopping) shutdown()
        scope.cancel()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Locanion:mock").apply {
                setReferenceCounted(false)
                acquire(24 * 60 * 60 * 1000L)
            }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_STATUS, "模拟状态", NotificationManager.IMPORTANCE_LOW).apply {
            setShowBadge(false)
        })
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ALERT, "异常提醒", NotificationManager.IMPORTANCE_HIGH))
    }

    private fun openAppIntent(): PendingIntent {
        val launch = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        } ?: Intent()
        return PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun serviceIntent(action: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, MockLocationService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun wifiSettingsIntent(): PendingIntent = PendingIntent.getActivity(
        this, 3, Intent(android.provider.Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(): Notification {
        val s = MockController.state.value
        val p = s.target ?: MockController.model.position
        val title = when (s.mode) {
            MockMode.ROUTE -> if (s.arrived) "路线 · 已到达" else "路线 · %.0f%%".format(Locale.US, s.routeProgress * 100)
            MockMode.JOYSTICK -> "摇杆"
            else -> "定位已锁定"
        } + if (s.paused) " · 已暂停" else ""
        val text = buildString {
            if (p != null) {
                append("%.6f, %.6f".format(Locale.US, p.lat, p.lng))
                val g = CoordConverter.wgsToGcj(p)
                append("  ·  GCJ %.6f, %.6f".format(Locale.US, g.lat, g.lng))
            }
            if (s.speed > 0) append("\n%.1f km/h  ·  %.0f°".format(Locale.US, s.speed * 3.6, s.bearing))
            if (s.mode == MockMode.ROUTE && !s.arrived) append("  ·  剩余 %s".format(formatDistance(s.routeRemaining)))
            if (wifiOn) append("\nWLAN 已开启，微信等应用可借此获取真实位置")
        }
        return NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_stat_locanion)
            .setContentTitle(title)
            .setContentText(text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent())
            .addAction(0, if (s.paused) "继续" else "暂停", serviceIntent(ACTION_TOGGLE_PAUSE, 1))
            .addAction(0, "停止", serviceIntent(ACTION_STOP, 2))
            .apply { if (wifiOn) addAction(0, "关闭 WLAN", wifiSettingsIntent()) }
            .build()
    }

    private fun updateNotification() {
        if (stopping) return
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
    }

    companion object {
        const val ACTION_STOP = "io.locanion.action.STOP"
        const val ACTION_TOGGLE_PAUSE = "io.locanion.action.TOGGLE_PAUSE"
        private const val CHANNEL_STATUS = "mock_status"
        private const val CHANNEL_ALERT = "mock_alert"
        private const val NOTIFICATION_ID = 1001
        private const val ALERT_ID = 1002

        fun formatDistance(m: Double): String =
            if (m >= 1000) "%.2f km".format(Locale.US, m / 1000) else "%.0f m".format(Locale.US, m)
    }
}
