package com.parentalcontrol.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.parentalcontrol.app.service.MonitoringService
import com.parentalcontrol.app.util.NotificationHelper

class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        Log.i(TAG, "Device boot/system event received: $action")

        val isBootOrRestart = action == Intent.ACTION_BOOT_COMPLETED ||
                action == Intent.ACTION_MY_PACKAGE_REPLACED ||
                action == "android.intent.action.QUICKBOOT_POWERON" ||
                action == "com.htc.intent.action.QUICKBOOT_POWERON" ||
                action == "android.intent.action.REBOOT"

        if (isBootOrRestart) {
            Log.i(TAG, "Starting parental control monitoring in silent standby mode ($action)")

            // Ensure notification channel exists before starting foreground service
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationHelper.createNotificationChannel(context)
            }

            // Start MonitoringService in silent background standby mode
            // (connects to backend, registers device if needed, sends heartbeats, syncs commands)
            try {
                MonitoringService.startStandby(context)
                Log.i(TAG, "MonitoringService standby started successfully on boot")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start MonitoringService standby on boot: ${e.message}", e)
            }
        }
    }
}
