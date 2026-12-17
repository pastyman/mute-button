package com.mutebutton.overlay

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log

/**
 * Quick Settings tile for mic + media mute via [MuteStateHub].
 *
 * **Active (blue) = unmuted / sound on**, **inactive = muted / sound off**.
 * When disabled in app settings, the tile is [Tile.STATE_UNAVAILABLE].
 */
class MuteTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        render()
    }

    override fun onClick() {
        super.onClick()
        val prefs = MutePreferences(this)
        if (!prefs.qsTileEnabled) {
            render()
            return
        }
        val muted = MuteStateHub.toggle(this)
        Log.i(TAG, "QS tile toggle → muted=$muted")
        render(muted)
    }

    private fun render(mutedOverride: Boolean? = null) {
        val tile = qsTile ?: return
        val prefs = MutePreferences(this)
        if (!prefs.qsTileEnabled) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.label = getString(R.string.tile_label)
            tile.contentDescription = getString(R.string.tile_disabled_cd)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = getString(R.string.tile_subtitle_disabled)
            }
            tile.icon = Icon.createWithResource(this, R.drawable.ic_mic_speaker_off)
            tile.updateTile()
            return
        }

        val muted = mutedOverride ?: MuteStateHub.isMuted(this)
        tile.state = if (muted) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.label = getString(R.string.tile_label)
        tile.contentDescription = getString(
            if (muted) R.string.tile_muted_cd else R.string.tile_unmuted_cd
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(
                if (muted) R.string.tile_subtitle_off else R.string.tile_subtitle_on
            )
        }
        tile.icon = Icon.createWithResource(
            this,
            if (muted) R.drawable.ic_mic_speaker_off else R.drawable.ic_mic_speaker_on
        )
        tile.updateTile()
    }

    companion object {
        private const val TAG = "MuteTileService"
    }
}
