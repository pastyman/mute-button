package com.mutebutton.overlay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.quicksettings.TileService

/**
 * Shared mute toggle for the overlay bubble and Quick Settings tile.
 * Updates [MuteController] / prefs, then notifies listeners so both UIs stay in sync.
 */
object MuteStateHub {

    const val ACTION_MUTE_CHANGED = "com.mutebutton.overlay.action.MUTE_CHANGED"
    const val EXTRA_MUTED = "muted"

    fun isMuted(context: Context): Boolean = MutePreferences(context).isMuted

    fun toggle(context: Context): Boolean {
        val muted = MuteController(context).toggle()
        notifyChanged(context, muted)
        return muted
    }

    fun notifyChanged(context: Context, muted: Boolean) {
        val app = context.applicationContext
        app.sendBroadcast(
            Intent(ACTION_MUTE_CHANGED)
                .setPackage(app.packageName)
                .putExtra(EXTRA_MUTED, muted)
        )
        // Ask the QS tile to refresh when the panel next listens / if already listening.
        runCatching {
            TileService.requestListeningState(
                app,
                ComponentName(app, MuteTileService::class.java)
            )
        }
    }
}
