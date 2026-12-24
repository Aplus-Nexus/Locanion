package io.locanion.core.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Apps with their own location SDK (WeChat, AMap, Baidu…) read nearby Wi-Fi BSSIDs and resolve them
 * on their servers, bypassing Android's providers. Without root the only defence is Wi-Fi off.
 */
object WifiGuard {
    fun isOn(context: Context): Boolean = runCatching {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java)
        wm.isWifiEnabled
    }.getOrDefault(false)

    fun state(context: Context): Flow<Boolean> = callbackFlow {
        val app = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { trySend(isOn(app)) }
        }
        ContextCompat.registerReceiver(
            app, receiver, IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        trySend(isOn(app))
        awaitClose { app.unregisterReceiver(receiver) }
    }.distinctUntilChanged()

    /** Quick toggle panel where available, full Wi-Fi settings otherwise. */
    fun open(context: Context) {
        val intents = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(Intent(Settings.Panel.ACTION_WIFI))
            add(Intent(Settings.ACTION_WIFI_SETTINGS))
        }
        for (i in intents) {
            if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        }
    }
}
