package com.sosplus.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.animation.OvershootInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.sosplus.app.util.AppPrefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Écran de démarrage natif (logo animé), indépendant du chargement WebView.
 * Premier lancement : ouvre le guide utilisateur.
 * Lancements suivants : ouvre directement la page de connexion / inscription.
 */
class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (handleDeepLink()) return

        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_splash)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val root = findViewById<View>(R.id.splashRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            v.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }

        playIntro()

        lifecycleScope.launch {
            delay(if (animationsDisabled()) 250L else 1150L)
            goNext()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (handleDeepLink()) return
    }

    /** Raccourcis de l'icône : sosplus://guide et sosplus://settings. */
    private fun handleDeepLink(): Boolean {
        val data = intent?.data ?: return false
        if (intent?.action != Intent.ACTION_VIEW || data.scheme != "sosplus") return false
        when (data.host) {
            "settings" -> startActivity(Intent(this, SettingsActivity::class.java))
            "guide" -> startActivity(
                Intent(this, GuideActivity::class.java).putExtra(GuideActivity.EXTRA_REPLAY, true),
            )
            else -> return false
        }
        finish()
        return true
    }

    private fun playIntro() {
        val logo = findViewById<View>(R.id.splashLogo)
        val title = findViewById<View>(R.id.splashTitle)
        val subtitle = findViewById<View>(R.id.splashSubtitle)
        val footer = findViewById<View>(R.id.splashFooter)
        if (animationsDisabled()) return

        val density = resources.displayMetrics.density
        logo.alpha = 0f
        logo.scaleX = 0.7f
        logo.scaleY = 0.7f
        title.alpha = 0f
        title.translationY = 18f * density
        subtitle.alpha = 0f
        subtitle.translationY = 14f * density
        footer.alpha = 0f

        logo.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(560L)
            .setInterpolator(OvershootInterpolator(1.5f))
            .start()
        title.animate().alpha(1f).translationY(0f).setStartDelay(170L).setDuration(420L).start()
        subtitle.animate().alpha(1f).translationY(0f).setStartDelay(290L).setDuration(420L).start()
        footer.animate().alpha(1f).setStartDelay(460L).setDuration(400L).start()
    }

    private fun animationsDisabled(): Boolean = try {
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (e: Exception) {
        false
    }

    @Suppress("DEPRECATION")
    private fun goNext() {
        if (isFinishing || isDestroyed) return
        val prefs = AppPrefs(this)
        val next = if (prefs.onboardingDone) MainActivity::class.java else GuideActivity::class.java
        startActivity(Intent(this, next))
        if (!animationsDisabled()) {
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
        finish()
    }
}
