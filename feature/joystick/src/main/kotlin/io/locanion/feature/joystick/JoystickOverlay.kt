package io.locanion.feature.joystick

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object JoystickOverlay {
    internal val _visible = MutableStateFlow(false)
    val visible = _visible.asStateFlow()

    fun canShow(context: Context) = Settings.canDrawOverlays(context)

    /** Returns false (and opens the system permission page) when overlay permission is missing. */
    fun show(context: Context): Boolean {
        if (!canShow(context)) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        context.startService(Intent(context, JoystickOverlayService::class.java))
        return true
    }

    fun hide(context: Context) {
        context.stopService(Intent(context, JoystickOverlayService::class.java))
    }

    fun toggle(context: Context) = if (visible.value) hide(context) else { show(context); Unit }
}
