package io.locanion.app

import android.app.Application
import io.locanion.core.ui.MapInit

class LocanionApp : Application() {
    override fun onCreate() {
        super.onCreate()
        MapInit.init(this)
    }
}
