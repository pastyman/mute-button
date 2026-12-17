package com.mutebutton.overlay

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.quicksettings.TileService
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial

/**
 * Settings for mute modes. If overlay permission is missing, redirects to the
 * Messenger-style [OverlayOnboardingActivity] (mandatory). Bubble/service stay
 * blocked until granted.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var preferences: MutePreferences

    private lateinit var statusText: TextView
    private lateinit var permissionGate: LinearLayout
    private lateinit var modesSection: LinearLayout
    private lateinit var bubbleSwitch: SwitchMaterial
    private lateinit var qsTileSwitch: SwitchMaterial
    private lateinit var tilePinHint: TextView
    private lateinit var overlayPermissionButton: MaterialButton
    private lateinit var micPermissionButton: MaterialButton
    private lateinit var doneButton: MaterialButton

    private var updatingSwitches = false

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshUi()
        if (!hasMicPermission()) {
            toast(R.string.mic_permission_body)
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* FGS notification best-effort but requested */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(this, OverlayOnboardingActivity::class.java))
            finish()
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            return
        }

        setContentView(R.layout.activity_main)
        preferences = MutePreferences(this)

        statusText = findViewById(R.id.statusText)
        permissionGate = findViewById(R.id.permissionGate)
        modesSection = findViewById(R.id.modesSection)
        bubbleSwitch = findViewById(R.id.bubbleSwitch)
        qsTileSwitch = findViewById(R.id.qsTileSwitch)
        tilePinHint = findViewById(R.id.tilePinHint)
        overlayPermissionButton = findViewById(R.id.overlayPermissionButton)
        micPermissionButton = findViewById(R.id.micPermissionButton)
        doneButton = findViewById(R.id.doneButton)

        // Gate is only a safety net if permission is revoked while settings is open.
        permissionGate.visibility = View.GONE
        overlayPermissionButton.setOnClickListener {
            startActivity(Intent(this, OverlayOnboardingActivity::class.java))
            finish()
        }
        micPermissionButton.setOnClickListener {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        doneButton.setOnClickListener { finish() }

        bubbleSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            onBubbleToggled(checked)
        }
        qsTileSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            onQsTileToggled(checked)
        }

        maybeRequestNotificationPermission()
        if (intent?.getBooleanExtra(EXTRA_FROM_ONBOARDING, false) == true && !hasMicPermission()) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::preferences.isInitialized) return
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(this, OverlayOnboardingActivity::class.java))
            finish()
            return
        }
        applyBubbleServiceState()
        refreshUi()
    }

    private fun onBubbleToggled(enabled: Boolean) {
        if (enabled) {
            if (!canDrawOverlays()) {
                updatingSwitches = true
                bubbleSwitch.isChecked = false
                updatingSwitches = false
                preferences.bubbleEnabled = false
                MuteOverlayService.stop(this)
                startActivity(Intent(this, OverlayOnboardingActivity::class.java))
                finish()
                return
            }
            preferences.bubbleEnabled = true
            if (!hasMicPermission()) {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            MuteOverlayService.start(this)
            toast(R.string.toast_bubble_on)
        } else {
            preferences.bubbleEnabled = false
            MuteOverlayService.stop(this)
            toast(R.string.toast_bubble_off)
        }
        refreshUi()
    }

    private fun onQsTileToggled(enabled: Boolean) {
        preferences.qsTileEnabled = enabled
        runCatching {
            TileService.requestListeningState(
                this,
                ComponentName(this, MuteTileService::class.java)
            )
        }
        toast(if (enabled) R.string.toast_qs_on else R.string.toast_qs_off)
        refreshUi()
    }

    private fun toast(messageRes: Int) {
        Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show()
    }

    private fun applyBubbleServiceState() {
        if (preferences.bubbleEnabled && canDrawOverlays()) {
            MuteOverlayService.start(this)
        } else {
            MuteOverlayService.stop(this)
        }
    }

    private fun refreshUi() {
        val overlayOk = canDrawOverlays()
        val micOk = hasMicPermission()

        permissionGate.visibility = if (overlayOk) View.GONE else View.VISIBLE
        bubbleSwitch.isEnabled = overlayOk

        updatingSwitches = true
        bubbleSwitch.isChecked = preferences.bubbleEnabled && overlayOk
        qsTileSwitch.isChecked = preferences.qsTileEnabled
        updatingSwitches = false

        micPermissionButton.visibility =
            if (overlayOk && !micOk) View.VISIBLE else View.GONE
        tilePinHint.visibility = if (preferences.qsTileEnabled) View.VISIBLE else View.GONE

        statusText.text = when {
            !overlayOk -> getString(R.string.status_permission_blocked)
            !preferences.bubbleEnabled && !preferences.qsTileEnabled ->
                getString(R.string.status_modes_none)
            else -> getString(R.string.status_settings_modes)
        }
    }

    private fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(this)

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object {
        const val EXTRA_SHOW_SETTINGS = "show_settings"
        const val EXTRA_FROM_ONBOARDING = "from_onboarding"
    }
}
