package com.parentalcontrol.app

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import com.parentalcontrol.app.util.NotificationHelper

class ParentalControlApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createNotificationChannel(this)

        // Ensure MainActivity is enabled if an older build disabled it directly
        try {
            val mainComponent = ComponentName(this, MainActivity::class.java)
            val state = packageManager.getComponentEnabledSetting(mainComponent)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                packageManager.setComponentEnabledSetting(
                    mainComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        } catch (_: Exception) {}
    }
}
