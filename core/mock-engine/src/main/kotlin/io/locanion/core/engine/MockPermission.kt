package io.locanion.core.engine

import android.app.AppOpsManager
import android.content.Context
import android.os.Build
import android.os.Process

@Suppress("DEPRECATION")
object MockPermission {
    /** True when this app is the selected mock-location app (app-op android:mock_location allowed). */
    fun isMockApp(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), context.packageName)
            }
        }.getOrDefault(AppOpsManager.MODE_ERRORED)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun adbCommand(context: Context) = "adb shell appops set ${context.packageName} android:mock_location allow"
}
