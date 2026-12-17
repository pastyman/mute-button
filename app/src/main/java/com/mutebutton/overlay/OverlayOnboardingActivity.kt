package com.mutebutton.overlay

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

/**
 * Messenger-style full-screen step for mandatory overlay permission:
 * explain → strong CTA → OEM/package-specific settings → seamless return → re-prompt if denied.
 */
class OverlayOnboardingActivity : AppCompatActivity() {

    private lateinit var content: View
    private lateinit var bubblePreview: ImageView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var hint: TextView
    private lateinit var cta: MaterialButton
    private lateinit var footnote: TextView

    private var pulseAnimator: ObjectAnimator? = null
    private var awaitingGrant = false

    private val overlayLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        awaitingGrant = false
        onReturnedFromSettings()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Settings.canDrawOverlays(this)) {
            continueToMain()
            return
        }

        setContentView(R.layout.activity_overlay_onboarding)
        content = findViewById(R.id.onboardingContent)
        bubblePreview = findViewById(R.id.bubblePreview)
        title = findViewById(R.id.onboardingTitle)
        body = findViewById(R.id.onboardingBody)
        hint = findViewById(R.id.onboardingHint)
        cta = findViewById(R.id.ctaButton)
        footnote = findViewById(R.id.onboardingFootnote)

        // Soft list tip always visible before leaving — OEMs often dump into a full apps list.
        hint.visibility = View.VISIBLE

        cta.setOnClickListener { startPermissionFlow() }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // Mandatory: leave the task rather than skipping into settings without grant.
                    moveTaskToBack(true)
                }
            }
        )
        playEnterMotion()
    }

    override fun onResume() {
        super.onResume()
        if (Settings.canDrawOverlays(this)) {
            continueToMain()
            return
        }
        // Some OEMs finish the settings activity without delivering the result callback.
        if (awaitingGrant) {
            awaitingGrant = false
            onReturnedFromSettings()
        }
    }

    private fun startPermissionFlow() {
        val plan = OverlayPermission.plan(this)
        if (plan.needsListGuidance) {
            hint.setText(R.string.onboarding_hint_list_emphasis)
        } else {
            hint.setText(R.string.onboarding_hint_list)
        }
        hint.animate().cancel()
        hint.alpha = 0.55f
        hint.animate().alpha(1f).setDuration(200).start()

        cta.isEnabled = false
        cta.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).withEndAction {
            cta.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            cta.isEnabled = true
            awaitingGrant = true
            launchSettings(plan.intent)
        }.start()
    }

    private fun launchSettings(intent: Intent) {
        val launch = Intent(intent).apply {
            flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
        }
        try {
            overlayLauncher.launch(launch)
        } catch (t: Throwable) {
            OverlayPermission.openForThisApp(this)
        }
    }

    private fun onReturnedFromSettings() {
        if (isFinishing) return
        if (Settings.canDrawOverlays(this)) {
            pulseAnimator?.cancel()
            bubblePreview.animate()
                .scaleX(1.1f).scaleY(1.1f)
                .setDuration(160)
                .withEndAction {
                    bubblePreview.animate().scaleX(1f).scaleY(1f).setDuration(140)
                        .withEndAction { continueToMain() }
                        .start()
                }.start()
            return
        }

        // Denied / dismissed — same screen, stronger re-prompt (Messenger pattern).
        title.setText(R.string.onboarding_title_denied)
        body.setText(R.string.onboarding_body_denied)
        hint.visibility = View.VISIBLE
        hint.setText(R.string.onboarding_hint_list_emphasis)
        cta.setText(R.string.onboarding_cta_retry)
        footnote.setText(R.string.onboarding_footnote_denied)
        ObjectAnimator.ofFloat(cta, View.TRANSLATION_X, 0f, -12f, 12f, -8f, 8f, 0f).apply {
            duration = 380
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    private fun continueToMain() {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(MainActivity.EXTRA_FROM_ONBOARDING, true)
            }
        )
        finish()
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    private fun playEnterMotion() {
        content.alpha = 0f
        content.translationY = 28f
        content.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(420)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .start()

        pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
            bubblePreview,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.06f, 1f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.06f, 1f)
        ).apply {
            duration = 1600
            repeatCount = ObjectAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    override fun onDestroy() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        super.onDestroy()
    }
}
