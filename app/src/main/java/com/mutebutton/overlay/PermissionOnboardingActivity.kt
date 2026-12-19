package com.mutebutton.overlay

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.google.android.material.button.MaterialButton

/**
 * Mandatory one-at-a-time permission coach, only when settings/UI launches:
 * 1. Notifications → 2. Record audio → 3. Overlay (OEM deep-link + coach).
 * Validates each before advancing; blocks until all granted.
 */
class PermissionOnboardingActivity : AppCompatActivity() {

    private lateinit var content: View
    private lateinit var bubblePreview: ImageView
    private lateinit var stepLabel: TextView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var coachHeading: TextView
    private lateinit var coachSteps: TextView
    private lateinit var hint: TextView
    private lateinit var cta: MaterialButton
    private lateinit var footnote: TextView

    private var pulseAnimator: ObjectAnimator? = null
    private var currentStep: AppPermissions.Step = AppPermissions.Step.NOTIFICATIONS
    private var awaitingOverlay = false
    private var leftForOverlay = false
    private var awaitingRuntimeReturn = false

    private val runtimePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        awaitingRuntimeReturn = false
        when (currentStep) {
            AppPermissions.Step.NOTIFICATIONS -> {
                if (granted || AppPermissions.hasNotifications(this)) {
                    advanceAfterGrant()
                } else {
                    showDeniedForRuntime(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            AppPermissions.Step.MICROPHONE -> {
                if (granted || AppPermissions.hasMicrophone(this)) {
                    advanceAfterGrant()
                } else {
                    showDeniedForRuntime(Manifest.permission.RECORD_AUDIO)
                }
            }
            AppPermissions.Step.OVERLAY -> Unit
        }
    }

    private val overlayLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        awaitingOverlay = false
        leftForOverlay = false
        onReturnedFromOverlaySettings()
    }

    private val appSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        awaitingRuntimeReturn = false
        // Re-validate whatever step we're on after returning from app settings.
        if (isCurrentStepGranted()) {
            advanceAfterGrant()
        } else {
            bindStep(currentStep, denied = true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AppPermissions.allGranted(this)) {
            continueToMain()
            return
        }

        setContentView(R.layout.activity_overlay_onboarding)
        EdgeToEdgeInsets.apply(this)
        content = findViewById(R.id.onboardingContent)
        bubblePreview = findViewById(R.id.bubblePreview)
        stepLabel = findViewById(R.id.onboardingStepLabel)
        title = findViewById(R.id.onboardingTitle)
        body = findViewById(R.id.onboardingBody)
        coachHeading = findViewById(R.id.coachHeading)
        coachSteps = findViewById(R.id.coachSteps)
        hint = findViewById(R.id.onboardingHint)
        cta = findViewById(R.id.ctaButton)
        footnote = findViewById(R.id.onboardingFootnote)

        cta.setOnClickListener { onCtaClicked() }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    moveTaskToBack(true)
                }
            }
        )

        val first = AppPermissions.nextMissing(this) ?: run {
            continueToMain()
            return
        }
        bindStep(first, denied = false)
        playEnterMotion()
    }

    override fun onPause() {
        super.onPause()
        if (awaitingOverlay) leftForOverlay = true
    }

    override fun onResume() {
        super.onResume()
        // Overlay may have been granted while we were in Settings without a result callback.
        if (currentStep == AppPermissions.Step.OVERLAY && AppPermissions.hasOverlay(this)) {
            AppPermissions.enableBubbleAfterOverlayGranted(this)
        }
        if (AppPermissions.allGranted(this)) {
            continueToMain()
            return
        }
        // Skip steps that became granted while we were away.
        val next = AppPermissions.nextMissing(this)
        if (next == null) {
            continueToMain()
            return
        }
        if (next != currentStep && !awaitingOverlay && !awaitingRuntimeReturn) {
            bindStep(next, denied = false)
            return
        }
        if (awaitingOverlay && leftForOverlay) {
            awaitingOverlay = false
            leftForOverlay = false
            onReturnedFromOverlaySettings()
        }
    }

    private fun onCtaClicked() {
        cta.isEnabled = false
        cta.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).withEndAction {
            cta.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            cta.isEnabled = true
            when (currentStep) {
                AppPermissions.Step.NOTIFICATIONS -> requestNotifications()
                AppPermissions.Step.MICROPHONE -> requestMicrophone()
                AppPermissions.Step.OVERLAY -> launchOverlaySettings()
            }
        }.start()
    }

    private fun requestNotifications() {
        if (AppPermissions.hasNotifications(this)) {
            advanceAfterGrant()
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            advanceAfterGrant()
            return
        }
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (!ActivityCompat.shouldShowRequestPermissionRationale(this, permission) &&
            wasRuntimeDeniedBefore(permission)
        ) {
            openAppNotificationSettings()
            return
        }
        markRuntimeAsked(permission)
        awaitingRuntimeReturn = true
        runtimePermissionLauncher.launch(permission)
    }

    private fun requestMicrophone() {
        if (AppPermissions.hasMicrophone(this)) {
            advanceAfterGrant()
            return
        }
        val permission = Manifest.permission.RECORD_AUDIO
        if (!ActivityCompat.shouldShowRequestPermissionRationale(this, permission) &&
            wasRuntimeDeniedBefore(permission)
        ) {
            openAppDetailsSettings()
            return
        }
        markRuntimeAsked(permission)
        awaitingRuntimeReturn = true
        runtimePermissionLauncher.launch(permission)
    }

    private fun launchOverlaySettings() {
        // Refresh overlay coach copy before leaving.
        applyOverlayCoach(OverlayPermission.plan(this))
        awaitingOverlay = true
        leftForOverlay = false
        val result = OverlayPermission.launchWithFallbacks(this, overlayLauncher)
        if (!result.started) {
            awaitingOverlay = false
            Toast.makeText(this, R.string.onboarding_launch_failed, Toast.LENGTH_LONG).show()
            bindStep(AppPermissions.Step.OVERLAY, denied = true, launchFailed = true)
            return
        }
        result.plan?.let { applyOverlayCoach(it) }
    }

    private fun onReturnedFromOverlaySettings() {
        if (isFinishing) return
        if (AppPermissions.hasOverlay(this)) {
            AppPermissions.enableBubbleAfterOverlayGranted(this)
            pulseAnimator?.cancel()
            bubblePreview.animate()
                .scaleX(1.1f).scaleY(1.1f)
                .setDuration(160)
                .withEndAction {
                    bubblePreview.animate().scaleX(1f).scaleY(1f).setDuration(140)
                        .withEndAction { advanceAfterGrant() }
                        .start()
                }.start()
            return
        }
        bindStep(AppPermissions.Step.OVERLAY, denied = true)
        shakeCta()
    }

    private fun advanceAfterGrant() {
        if (currentStep == AppPermissions.Step.OVERLAY && AppPermissions.hasOverlay(this)) {
            AppPermissions.enableBubbleAfterOverlayGranted(this)
        }
        val next = AppPermissions.nextMissing(this)
        if (next == null) {
            continueToMain()
            return
        }
        content.animate().alpha(0f).setDuration(160).withEndAction {
            bindStep(next, denied = false)
            content.animate().alpha(1f).setDuration(220).start()
        }.start()
    }

    private fun bindStep(
        step: AppPermissions.Step,
        denied: Boolean,
        launchFailed: Boolean = false
    ) {
        currentStep = step
        val (index, total) = AppPermissions.stepProgress(step)
        stepLabel.text = getString(R.string.onboarding_step_progress, index, total)
        footnote.setText(R.string.onboarding_footnote_chain)

        when (step) {
            AppPermissions.Step.NOTIFICATIONS -> {
                title.setText(
                    if (denied) R.string.perm_notif_title_denied else R.string.perm_notif_title
                )
                body.setText(
                    if (denied) R.string.perm_notif_body_denied else R.string.perm_notif_body
                )
                coachHeading.setText(R.string.perm_notif_coach_heading)
                coachSteps.setText(R.string.perm_notif_coach_steps)
                hint.setText(R.string.perm_notif_hint)
                cta.setText(if (denied) R.string.onboarding_cta_retry else R.string.perm_notif_cta)
            }
            AppPermissions.Step.MICROPHONE -> {
                title.setText(
                    if (denied) R.string.perm_mic_title_denied else R.string.perm_mic_title
                )
                body.setText(
                    if (denied) R.string.perm_mic_body_denied else R.string.perm_mic_body
                )
                coachHeading.setText(R.string.perm_mic_coach_heading)
                coachSteps.setText(R.string.perm_mic_coach_steps)
                hint.setText(R.string.perm_mic_hint)
                cta.setText(if (denied) R.string.onboarding_cta_retry else R.string.perm_mic_cta)
            }
            AppPermissions.Step.OVERLAY -> {
                title.setText(
                    if (denied) R.string.onboarding_title_denied else R.string.onboarding_title
                )
                when {
                    launchFailed -> body.setText(R.string.onboarding_body_launch_failed)
                    denied -> body.setText(R.string.onboarding_body_denied)
                    else -> body.setText(R.string.onboarding_body)
                }
                applyOverlayCoach(OverlayPermission.plan(this))
                if (denied) {
                    coachHeading.setText(R.string.onboarding_coach_heading_list)
                    coachSteps.setText(R.string.onboarding_coach_steps_list)
                    hint.setText(R.string.onboarding_hint_list)
                    footnote.setText(R.string.onboarding_footnote_denied)
                }
                cta.setText(if (denied) R.string.onboarding_cta_retry else R.string.onboarding_cta)
            }
        }
    }

    private fun applyOverlayCoach(plan: OverlayPermission.OpenPlan) {
        if (plan.needsListGuidance) {
            coachHeading.setText(R.string.onboarding_coach_heading_list)
            coachSteps.setText(R.string.onboarding_coach_steps_list)
            hint.setText(R.string.onboarding_hint_list)
            if (currentStep == AppPermissions.Step.OVERLAY) {
                // Keep denied body if already set; otherwise list body.
            }
        } else {
            coachHeading.setText(R.string.onboarding_coach_heading_app)
            coachSteps.setText(R.string.onboarding_coach_steps_app)
            hint.setText(R.string.onboarding_hint_app)
        }
    }

    private fun showDeniedForRuntime(permission: String) {
        bindStep(currentStep, denied = true)
        shakeCta()
        if (!ActivityCompat.shouldShowRequestPermissionRationale(this, permission) &&
            wasRuntimeDeniedBefore(permission)
        ) {
            hint.setText(R.string.perm_open_settings_hint)
        }
    }

    private fun isCurrentStepGranted(): Boolean = when (currentStep) {
        AppPermissions.Step.NOTIFICATIONS -> AppPermissions.hasNotifications(this)
        AppPermissions.Step.MICROPHONE -> AppPermissions.hasMicrophone(this)
        AppPermissions.Step.OVERLAY -> AppPermissions.hasOverlay(this)
    }

    private fun openAppNotificationSettings() {
        awaitingRuntimeReturn = true
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
        } else {
            appDetailsIntent()
        }
        try {
            appSettingsLauncher.launch(intent)
        } catch (_: Throwable) {
            appSettingsLauncher.launch(appDetailsIntent())
        }
    }

    private fun openAppDetailsSettings() {
        awaitingRuntimeReturn = true
        appSettingsLauncher.launch(appDetailsIntent())
    }

    private fun appDetailsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
        }

    private fun prefs() = getSharedPreferences("perm_chain", MODE_PRIVATE)

    private fun markRuntimeAsked(permission: String) {
        prefs().edit().putBoolean("asked_$permission", true).apply()
    }

    private fun wasRuntimeDeniedBefore(permission: String): Boolean =
        prefs().getBoolean("asked_$permission", false)

    private fun shakeCta() {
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
