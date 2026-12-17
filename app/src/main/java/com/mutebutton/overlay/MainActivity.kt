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
 * Settings for mute modes. Overlay permission is **mandatory**: until granted,
 * the bubble/service stay off and a clear gate UI prompts the user to open the
 * **app-specific** overlay settings (`package:` URI), with a retry button.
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
    private var autoPromptedOverlay = false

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

    /** Return here after the per-app overlay permission screen. */
    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        onReturnedFromOverlaySettings()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

        overlayPermissionButton.setOnClickListener { openOverlaySettings() }
        micPermissionButton.setOnClickListener {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        doneButton.setOnClickListener {
            if (!canDrawOverlays()) {
                toast(R.string.permission_denied_toast)
                openOverlaySettings()
                return@setOnClickListener
            }
            finish()
        }

        bubbleSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            onBubbleToggled(checked)
        }
        qsTileSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            onQsTileToggled(checked)
        }

        maybeRequestNotificationPermission()
        // First paint: if overlay missing, force the app-specific settings flow once.
        if (!canDrawOverlays() && !autoPromptedOverlay) {
            autoPromptedOverlay = true
            openOverlaySettings()
        }
    }

    override fun onResume() {
        super.onResume()
        // Always keep the service stopped until overlay is granted.
        applyBubbleServiceState()
        refreshUi()
    }

    private fun onReturnedFromOverlaySettings() {
        applyBubbleServiceState()
        refreshUi()
        if (!canDrawOverlays()) {
            toast(R.string.permission_denied_toast)
            // Keep gate visible; user must tap Grant again.
            return
        }
        // Overlay granted — request mic if still missing, then honor bubble preference.
        if (!hasMicPermission()) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        if (preferences.bubbleEnabled) {
            MuteOverlayService.start(this)
            toast(R.string.toast_bubble_on)
        }
    }

    private fun onBubbleToggled(enabled: Boolean) {
        if (enabled) {
            if (!canDrawOverlays()) {
                updatingSwitches = true
                bubbleSwitch.isChecked = false
                updatingSwitches = false
                preferences.bubbleEnabled = false
                MuteOverlayService.stop(this)
                toast(R.string.permission_denied_toast)
                openOverlaySettings()
                refreshUi()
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
            // Block service until overlay is granted (also safe if already stopped).
            MuteOverlayService.stop(this)
        }
    }

    private fun refreshUi() {
        val overlayOk = canDrawOverlays()
        val micOk = hasMicPermission()

        permissionGate.visibility = if (overlayOk) View.GONE else View.VISIBLE
        // Modes remain visible so QS can be configured, but bubble is hard-blocked.
        bubbleSwitch.isEnabled = overlayOk
        doneButton.isEnabled = true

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

    /**
     * Deep-link to **this app’s** overlay toggle (`package:com.mutebutton.overlay`),
     * not the generic “apps that can draw over other apps” list.
     */
    private fun openOverlaySettings() {
        val intent = OverlayPermission.appOverlayIntent(this).apply {
            flags = flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
        }
        try {
            overlayPermissionLauncher.launch(intent)
        } catch (t: Throwable) {
            OverlayPermission.openForThisApp(this)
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
    }
}
