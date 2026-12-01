package com.parentalcontrol.app.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log

object AppVisibilityHelper {
    private const val TAG = "AppVisibilityHelper"
    const val LAUNCHER_ALIAS_CLASS = "com.parentalcontrol.app.LauncherAlias"
    const val MAIN_ACTIVITY_CLASS = "com.parentalcontrol.app.MainActivity"

    /**
     * Hides the app icon from the launcher / home screen by disabling the activity-alias.
     * The underlying MainActivity remains fully enabled and runnable.
     */
    fun hideAppIcon(context: Context) {
        try {
            // Ensure MainActivity itself is enabled (recovers from any previous builds that disabled it)
            val mainComponent = ComponentName(context, MAIN_ACTIVITY_CLASS)
            val mainState = context.packageManager.getComponentEnabledSetting(mainComponent)
            if (mainState == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                context.packageManager.setComponentEnabledSetting(
                    mainComponent,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }

            // Disable LauncherAlias to hide icon from home screen / launcher
            val aliasComponent = ComponentName(context, LAUNCHER_ALIAS_CLASS)
            context.packageManager.setComponentEnabledSetting(
                aliasComponent,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
            Log.i(TAG, "App icon hidden successfully via LauncherAlias")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to hide app icon: ${e.message}", e)
        }
    }

    /**
     * Re-enables the launcher icon if needed.
     */
    fun showAppIcon(context: Context) {
        try {
            val aliasComponent = ComponentName(context, LAUNCHER_ALIAS_CLASS)
            context.packageManager.setComponentEnabledSetting(
                aliasComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            Log.i(TAG, "App icon restored via LauncherAlias")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to show app icon: ${e.message}", e)
        }
    }
}
