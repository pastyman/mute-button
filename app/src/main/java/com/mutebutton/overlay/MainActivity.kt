package com.mutebutton.overlay

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.service.quicksettings.TileService
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial

/**
 * Settings for mute modes. On launch, if any required permission is missing,
 * redirects to [PermissionOnboardingActivity] (notifications → mic → overlay).
 * Does not start that chain from background/service alone.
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (!AppPermissions.allGranted(this)) {
            openPermissionChain()
            return
        }

        setContentView(R.layout.activity_main)
        EdgeToEdgeInsets.apply(this)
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

        permissionGate.visibility = View.GONE
        micPermissionButton.visibility = View.GONE
        overlayPermissionButton.setOnClickListener { openPermissionChain() }
        micPermissionButton.setOnClickListener { openPermissionChain() }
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
        if (!::preferences.isInitialized) return
        if (!AppPermissions.allGranted(this)) {
            openPermissionChain()
            return
        }
        applyBubbleServiceState()
        refreshUi()
    }

    private fun openPermissionChain() {
        startActivity(Intent(this, PermissionOnboardingActivity::class.java))
        finish()
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    private fun onBubbleToggled(enabled: Boolean) {
        if (enabled) {
            if (!AppPermissions.allGranted(this)) {
                updatingSwitches = true
                bubbleSwitch.isChecked = false
                updatingSwitches = false
                preferences.bubbleEnabled = false
                MuteOverlayService.stop(this)
                openPermissionChain()
                return
            }
            preferences.bubbleEnabled = true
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
        if (preferences.bubbleEnabled && AppPermissions.hasOverlay(this)) {
            MuteOverlayService.start(this)
        } else {
            MuteOverlayService.stop(this)
        }
    }

    private fun refreshUi() {
        val allOk = AppPermissions.allGranted(this)
        val overlayOk = AppPermissions.hasOverlay(this)

        permissionGate.visibility = if (allOk) View.GONE else View.VISIBLE
        bubbleSwitch.isEnabled = allOk
        micPermissionButton.visibility = View.GONE

        updatingSwitches = true
        bubbleSwitch.isChecked = preferences.bubbleEnabled && overlayOk
        qsTileSwitch.isChecked = preferences.qsTileEnabled
        updatingSwitches = false

        tilePinHint.visibility = if (preferences.qsTileEnabled) View.VISIBLE else View.GONE

        statusText.text = when {
            !allOk -> getString(R.string.status_permission_blocked)
            !preferences.bubbleEnabled && !preferences.qsTileEnabled ->
                getString(R.string.status_modes_none)
            else -> getString(R.string.status_settings_modes)
        }
    }

    companion object {
        const val EXTRA_SHOW_SETTINGS = "show_settings"
        const val EXTRA_FROM_ONBOARDING = "from_onboarding"
    }
}
