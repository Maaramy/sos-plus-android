package com.sosplus.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.materialswitch.MaterialSwitch
import com.sosplus.app.util.AppPrefs

/** Paramètres de l'application : guide, autorisations, cache, à propos. */
class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: AppPrefs
    private lateinit var locationStatus: TextView
    private lateinit var locationAction: TextView
    private lateinit var switchNotifications: MaterialSwitch
    private var suppressSwitch = false
    private var pendingEnableNotifications = false

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                result[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                AppPrefs.hasLocationPermission(this)
            if (!granted) {
                Toast.makeText(this, R.string.geo_denied, Toast.LENGTH_LONG).show()
            }
            updatePermissionUi()
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val wanted = pendingEnableNotifications
            pendingEnableNotifications = false
            if (wanted) {
                prefs.notificationsEnabled = granted
                suppressSwitch = true
                switchNotifications.isChecked = granted && AppPrefs.hasNotificationPermission(this)
                suppressSwitch = false
                if (!granted) {
                    Toast.makeText(this, R.string.settings_notifications_denied, Toast.LENGTH_LONG).show()
                }
            }
            updatePermissionUi()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = AppPrefs(this)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_settings)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val root = findViewById<View>(R.id.settingsRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            v.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationIcon(R.drawable.ic_arrow_left)
        toolbar.setNavigationIconTint(ContextCompat.getColor(this, R.color.ink))
        toolbar.setNavigationOnClickListener { finish() }

        locationStatus = findViewById(R.id.locationStatus)
        locationAction = findViewById(R.id.locationAction)
        switchNotifications = findViewById(R.id.switchNotifications)
        findViewById<TextView>(R.id.aboutSubtitle).text =
            getString(R.string.settings_about_subtitle, BuildConfig.VERSION_NAME)

        findViewById<View>(R.id.rowGuide).setOnClickListener {
            startActivity(
                Intent(this, GuideActivity::class.java).putExtra(GuideActivity.EXTRA_REPLAY, true),
            )
        }

        findViewById<View>(R.id.rowLocation).setOnClickListener {
            if (AppPrefs.hasLocationPermission(this)) {
                openAppSettings()
            } else {
                prefs.locationPermissionRequested = true
                try {
                    locationPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                } catch (e: Exception) {
                    openAppSettings()
                }
            }
        }

        switchNotifications.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitch) return@setOnCheckedChangeListener
            if (!isChecked) {
                prefs.notificationsEnabled = false
                updatePermissionUi()
                return@setOnCheckedChangeListener
            }
            if (!AppPrefs.hasNotificationPermission(this)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pendingEnableNotifications = true
                    prefs.notificationPermissionRequested = true
                    suppressSwitch = true
                    switchNotifications.isChecked = false
                    suppressSwitch = false
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    prefs.notificationsEnabled = true
                }
            } else {
                prefs.notificationsEnabled = true
            }
            updatePermissionUi()
        }

        findViewById<View>(R.id.rowSite).setOnClickListener { openSite() }
        findViewById<View>(R.id.rowPermissions).setOnClickListener { openAppSettings() }
        findViewById<View>(R.id.rowCache).setOnClickListener {
            prefs.clearCacheOnResume = true
            Toast.makeText(this, R.string.settings_cache_pending, Toast.LENGTH_SHORT).show()
        }

        updatePermissionUi()
    }

    override fun onResume() {
        super.onResume()
        updatePermissionUi()
    }

    private fun updatePermissionUi() {
        val hasLocation = AppPrefs.hasLocationPermission(this)
        locationStatus.setText(
            if (hasLocation) R.string.settings_location_granted else R.string.settings_location_denied,
        )
        locationAction.setText(
            if (hasLocation) R.string.settings_location_action_manage else R.string.settings_location_action_allow,
        )
        suppressSwitch = true
        switchNotifications.isChecked =
            prefs.notificationsEnabled && AppPrefs.hasNotificationPermission(this)
        suppressSwitch = false
    }

    private fun openAppSettings() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + packageName),
                ),
            )
        } catch (e: Exception) {
            Toast.makeText(this, R.string.no_app_found, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSite() {
        val uri = Uri.parse(SITE_URL)
        try {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .setUrlBarHidingEnabled(true)
                .build()
                .launchUrl(this, uri)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (e2: Exception) {
                Toast.makeText(this, R.string.no_app_found, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private companion object {
        const val SITE_URL = "https://sosplus.freebuff.site/"
    }
}
