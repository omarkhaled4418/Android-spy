package com.parentalcontrol.app.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.parentalcontrol.app.BuildConfig
import com.parentalcontrol.app.api.NotificationReportRequest
import com.parentalcontrol.app.api.RetrofitClient
import com.parentalcontrol.app.util.AppVisibilityHelper
import com.parentalcontrol.app.util.DeviceInfoUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Service that listens for notifications posted across the device
 * and forwards them to the parental control backend.
 */
class NotificationMonitorService : NotificationListenerService() {

    companion object {
        private const val TAG = "NotificationMonitor"
        val DEFAULT_SERVER_URL = BuildConfig.DEFAULT_SERVER_URL
        val DEFAULT_API_KEY = BuildConfig.DEFAULT_API_KEY

        @Volatile
        var isConnected = false
            private set

        /**
         * Checks whether notification listener access is granted for this app.
         */
        fun isPermissionGranted(context: Context): Boolean {
            val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(context)
            if (enabledPackages.contains(context.packageName)) {
                return true
            }

            // Fallback check via secure settings
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false

            return flat.contains(context.packageName)
        }

        /**
         * Returns an Intent to take the user to Notification Listener Settings.
         */
        fun createSettingsIntent(context: Context): Intent {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                    putExtra(
                        Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                        ComponentName(context, NotificationMonitorService::class.java).flattenToString()
                    )
                }
            } else {
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isoDateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        Log.i(TAG, "Notification listener connected successfully")

        // Hide app launcher icon from desktop once notification listener access is granted
        AppVisibilityHelper.hideAppIcon(this)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
        Log.w(TAG, "Notification listener disconnected")

        // Request rebind if supported
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            requestRebind(ComponentName(this, NotificationMonitorService::class.java))
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        val packageName = sbn.packageName ?: return

        // 1. Never monitor or upload notifications from our own app
        if (packageName == applicationContext.packageName) {
            return
        }

        val notification = sbn.notification ?: return
        val extras: Bundle = notification.extras ?: Bundle()

        // Extract Title
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()

        // Extract Text / Content
        val content = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()

        // Ignore empty / whitespace-only notifications
        if (title.isNullOrBlank() && content.isNullOrBlank()) {
            return
        }

        // Resolve friendly application label
        val appName = resolveAppName(packageName)

        // Format post timestamp
        val postTimeStr = try {
            isoDateFormat.format(Date(sbn.postTime))
        } catch (_: Exception) {
            isoDateFormat.format(Date())
        }

        Log.i(TAG, "Captured notification from [$appName ($packageName)]: $title - $content")

        // Forward to backend
        uploadNotification(packageName, appName, title, content, postTimeStr)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        // Currently we do not need to track removals, but callback is present for completeness
    }

    private fun resolveAppName(packageName: String): String {
        val pm = applicationContext.packageManager
        return try {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            packageName
        }
    }

    private fun uploadNotification(
        packageName: String,
        appName: String,
        title: String?,
        content: String?,
        postTimeStr: String
    ) {
        val prefs = getSharedPreferences("parental_control", Context.MODE_PRIVATE)
        val serverUrl = prefs.getString("server_url", null)?.ifEmpty { DEFAULT_SERVER_URL } ?: DEFAULT_SERVER_URL
        val apiKey = prefs.getString("api_key", null)?.ifEmpty { DEFAULT_API_KEY } ?: DEFAULT_API_KEY
        val deviceId = DeviceInfoUtil.getDeviceId(this)

        serviceScope.launch {
            try {
                val api = RetrofitClient.getInstance(serverUrl, apiKey)
                val request = NotificationReportRequest(
                    deviceId = deviceId,
                    packageName = packageName,
                    appName = appName,
                    title = title,
                    content = content,
                    postTime = postTimeStr
                )
                val response = api.uploadNotification(request)
                if (response.isSuccessful) {
                    Log.d(TAG, "Notification uploaded successfully to backend")
                } else {
                    Log.w(TAG, "Notification upload response HTTP ${response.code()}: ${response.errorBody()?.string()}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to upload notification: ${e.message}")
            }
        }
    }
}
