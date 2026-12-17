package com.mutebutton.overlay

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.quicksettings.TileService
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial

/**
 * Settings for mute modes: draggable overlay bubble and Quick Settings Sound tile.
 * Background-friendly — configure toggles here, then leave; no persistent status screen.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var preferences: MutePreferences

    private lateinit var statusText: TextView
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
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* best-effort for FGS notification */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        preferences = MutePreferences(this)
        maybeRequestNotificationPermission()

        statusText = findViewById(R.id.statusText)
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
        doneButton.setOnClickListener { finish() }

        bubbleSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            onBubbleToggled(checked)
        }
        qsTileSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            onQsTileToggled(checked)
        }
    }

    override fun onResume() {
        super.onResume()
        applyBubbleServiceState()
        refreshUi()
    }

    private fun onBubbleToggled(enabled: Boolean) {
        if (enabled) {
            preferences.bubbleEnabled = true
            if (!canDrawOverlays()) {
                updatingSwitches = true
                bubbleSwitch.isChecked = false
                updatingSwitches = false
                openOverlaySettings()
                refreshUi()
                return
            }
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
            // stopService is safe when the service is not running — unlike the old
            // startService(ACTION_STOP) path, which created the service and crashed
            // without overlay permission.
            MuteOverlayService.stop(this)
        }
    }

    private fun refreshUi() {
        val overlayOk = canDrawOverlays()
        val micOk = hasMicPermission()

        updatingSwitches = true
        bubbleSwitch.isChecked = preferences.bubbleEnabled && overlayOk
        qsTileSwitch.isChecked = preferences.qsTileEnabled
        updatingSwitches = false

        overlayPermissionButton.visibility = if (overlayOk) View.GONE else View.VISIBLE
        micPermissionButton.visibility = if (micOk) View.GONE else View.VISIBLE
        tilePinHint.visibility = if (preferences.qsTileEnabled) View.VISIBLE else View.GONE

        statusText.text = when {
            preferences.bubbleEnabled && !overlayOk ->
                getString(R.string.status_need_overlay_for_bubble)
            !preferences.bubbleEnabled && !preferences.qsTileEnabled ->
                getString(R.string.status_modes_none)
            else -> getString(R.string.status_settings_modes)
        }
    }

    private fun openOverlaySettings() {
        startActivity(
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
        )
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
        /** Kept for notification PendingIntent compatibility. */
        const val EXTRA_SHOW_SETTINGS = "show_settings"
    }
}
