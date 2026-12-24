package io.locanion.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import io.locanion.core.ui.LocanionTheme
import io.locanion.core.ui.toast
import io.locanion.feature.map.IncomingPoint

class MainActivity : ComponentActivity() {
    private val incoming = mutableStateOf<IncomingPoint?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            LocanionTheme {
                LocanionRoot(incoming = incoming.value, onIncomingConsumed = { incoming.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW || intent.data?.scheme != "geo") return
        val p = GeoIntent.parse(intent.data)
        if (p == null) toast("无法识别的位置链接") else incoming.value = p
    }
}
