package com.sosplus.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import com.sosplus.app.util.AppPrefs

/**
 * Guide utilisateur natif (Splash Screen-guide).
 * Affiché au premier lancement, puis accessible depuis les paramètres.
 */
class GuideActivity : AppCompatActivity() {

    private data class ServiceItem(val icon: Int, val title: Int, val subtitle: Int)
    private data class StepItem(val image: Int, val imageDesc: Int, val title: Int, val text: Int)

    private lateinit var prefs: AppPrefs
    private var replay = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        replay = intent.getBooleanExtra(EXTRA_REPLAY, false)
        prefs = AppPrefs(this)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_guide)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val root = findViewById<View>(R.id.guideRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            v.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }

        buildServices()
        buildSteps()

        findViewById<View>(R.id.btnStart).setOnClickListener { completeGuide() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                completeGuide()
            }
        })

        playIntro()
    }

    private fun completeGuide() {
        prefs.onboardingDone = true
        if (replay) {
            finish()
            return
        }
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun buildServices() {
        val items = listOf(
            ServiceItem(
                R.drawable.ic_wrench,
                R.string.service_breakdown_title,
                R.string.service_breakdown_desc,
            ),
            ServiceItem(
                R.drawable.ic_truck,
                R.string.service_towing_title,
                R.string.service_towing_desc,
            ),
            ServiceItem(
                R.drawable.ic_battery_charging,
                R.string.service_battery_title,
                R.string.service_battery_desc,
            ),
            ServiceItem(
                R.drawable.ic_life_buoy,
                R.string.service_tires_title,
                R.string.service_tires_desc,
            ),
            ServiceItem(
                R.drawable.ic_shield_check,
                R.string.service_assistance_title,
                R.string.service_assistance_desc,
            ),
        )

        val container = findViewById<LinearLayout>(R.id.servicesContainer)
        val gap = dp(10)
        var row: LinearLayout? = null

        items.forEachIndexed { index, item ->
            val tile = layoutInflater.inflate(R.layout.item_service, container, false)
            tile.findViewById<ImageView>(R.id.serviceIcon).setImageResource(item.icon)
            tile.findViewById<TextView>(R.id.serviceTitle).text = getString(item.title)
            tile.findViewById<TextView>(R.id.serviceSubtitle).text = getString(item.subtitle)

            if (index < 4) {
                if (index % 2 == 0) {
                    row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { topMargin = gap }
                    }
                    container.addView(row)
                }
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                if (index % 2 == 1) lp.marginStart = gap
                tile.layoutParams = lp
                row?.addView(tile)
            } else {
                tile.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = gap }
                container.addView(tile)
            }
        }
    }

    private fun buildSteps() {
        val items = listOf(
            StepItem(
                R.drawable.illus_request,
                R.string.cd_illus_request,
                R.string.step1_title,
                R.string.step1_text,
            ),
            StepItem(
                R.drawable.illus_mechanic,
                R.string.cd_illus_mechanic,
                R.string.step2_title,
                R.string.step2_text,
            ),
            StepItem(
                R.drawable.illus_tracking,
                R.string.cd_illus_tracking,
                R.string.step3_title,
                R.string.step3_text,
            ),
        )

        val container = findViewById<LinearLayout>(R.id.stepsContainer)
        items.forEachIndexed { index, item ->
            val card = layoutInflater.inflate(R.layout.item_step, container, false)
            card.findViewById<ImageView>(R.id.stepImage).apply {
                setImageResource(item.image)
                contentDescription = getString(item.imageDesc)
            }
            card.findViewById<TextView>(R.id.stepBadge).text = (index + 1).toString()
            card.findViewById<TextView>(R.id.stepTitle).setText(item.title)
            card.findViewById<TextView>(R.id.stepText).setText(item.text)
            container.addView(card)
        }
    }

    private fun playIntro() {
        if (animationsDisabled()) return
        val logo = findViewById<View>(R.id.guideLogo)
        val sections = listOf(
            findViewById<View>(R.id.servicesSection),
            findViewById<View>(R.id.stepsSection),
        )

        logo.alpha = 0f
        logo.scaleX = 0.7f
        logo.scaleY = 0.7f
        logo.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(80L)
            .setDuration(520L)
            .setInterpolator(OvershootInterpolator(1.4f))
            .start()

        sections.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = dp(18).toFloat()
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(160L + index * 110L)
                .setDuration(420L)
                .start()
        }
    }

    private fun animationsDisabled(): Boolean = try {
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (e: Exception) {
        false
    }

    private fun dp(value: Int): Int = (resources.displayMetrics.density * value).toInt()

    companion object {
        const val EXTRA_REPLAY = "replay"
    }
}
