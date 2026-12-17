package com.mutebutton.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Restarts the mute overlay after reboot when the user left it enabled.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = MutePreferences(context)
        if (prefs.bubbleEnabled && Settings.canDrawOverlays(context)) {
            MuteOverlayService.start(context)
        }
    }
}
