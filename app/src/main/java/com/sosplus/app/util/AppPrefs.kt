package com.sosplus.app.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Small local preferences: guide status, notification settings and permission flags. */
class AppPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("sos_prefs", Context.MODE_PRIVATE)

    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(value) {
            prefs.edit().putBoolean("onboarding_done", value).apply()
        }

    var notificationsEnabled: Boolean
        get() = prefs.getBoolean("notifications_enabled", true)
        set(value) {
            prefs.edit().putBoolean("notifications_enabled", value).apply()
        }

    var notificationPermissionRequested: Boolean
        get() = prefs.getBoolean("notif_perm_requested", false)
        set(value) {
            prefs.edit().putBoolean("notif_perm_requested", value).apply()
        }

    var lastUnreadCount: Int
        get() = prefs.getInt("last_unread_count", 0)
        set(value) {
            prefs.edit().putInt("last_unread_count", value).apply()
        }

    var locationPermissionRequested: Boolean
        get() = prefs.getBoolean("loc_perm_requested", false)
        set(value) {
            prefs.edit().putBoolean("loc_perm_requested", value).apply()
        }

    var clearCacheOnResume: Boolean
        get() = prefs.getBoolean("clear_cache_on_resume", false)
        set(value) {
            prefs.edit().putBoolean("clear_cache_on_resume", value).apply()
        }

    companion object {
        fun hasLocationPermission(context: Context): Boolean {
            val fine = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            val coarse = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            return fine || coarse
        }

        fun hasCameraPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA,
            ) == PackageManager.PERMISSION_GRANTED

        fun hasNotificationPermission(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }
}
