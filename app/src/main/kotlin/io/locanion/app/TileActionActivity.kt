package io.locanion.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import io.locanion.core.database.LocanionData
import io.locanion.core.engine.MockController
import io.locanion.core.engine.MockPermission
import io.locanion.core.ui.hasLocationPermission
import kotlinx.coroutines.runBlocking

/** Invisible trampoline that resumes the last mock point from the Quick Settings tile. */
class TileActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val data = LocanionData.get(this)
        val s = runBlocking { data.settings.current() }
        val last = s.lastPoint
        if (last == null || !hasLocationPermission() || !MockPermission.isMockApp(this)) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            MockController.startStatic(this, last, s.lastAltitude, s.accuracy)
            runBlocking { data.settings.update { it.copy(lastActive = true) } }
        }
        finish()
        overridePendingTransition(0, 0)
    }
}
