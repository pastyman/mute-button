package com.mutebutton.overlay

import android.content.Context
import android.content.SharedPreferences

/**
 * Persists mute state, mode toggles (bubble / QS tile), volumes, and bubble position.
 */
class MutePreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var isMuted: Boolean
        get() = prefs.getBoolean(KEY_MUTED, false)
        set(value) = prefs.edit().putBoolean(KEY_MUTED, value).apply()

    /** Draggable on-screen bubble (starts/stops MuteOverlayService). */
    var bubbleEnabled: Boolean
        get() {
            if (prefs.contains(KEY_BUBBLE_ENABLED)) {
                return prefs.getBoolean(KEY_BUBBLE_ENABLED, false)
            }
            // Migrate legacy overlay_enabled from earlier builds.
            return prefs.getBoolean(KEY_OVERLAY_ENABLED_LEGACY, false)
        }
        set(value) = prefs.edit()
            .putBoolean(KEY_BUBBLE_ENABLED, value)
            .putBoolean(KEY_OVERLAY_ENABLED_LEGACY, value)
            .apply()

    /** @deprecated Use [bubbleEnabled]. */
    var overlayEnabled: Boolean
        get() = bubbleEnabled
        set(value) {
            bubbleEnabled = value
        }

    /** When false, the Quick Settings Sound tile shows as unavailable. */
    var qsTileEnabled: Boolean
        get() = prefs.getBoolean(KEY_QS_TILE_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_QS_TILE_ENABLED, value).apply()

    var savedMusicVolume: Int
        get() = prefs.getInt(KEY_MUSIC_VOLUME, -1)
        set(value) = prefs.edit().putInt(KEY_MUSIC_VOLUME, value).apply()

    var savedVoiceCallVolume: Int
        get() = prefs.getInt(KEY_VOICE_VOLUME, -1)
        set(value) = prefs.edit().putInt(KEY_VOICE_VOLUME, value).apply()

    var savedSystemVolume: Int
        get() = prefs.getInt(KEY_SYSTEM_VOLUME, -1)
        set(value) = prefs.edit().putInt(KEY_SYSTEM_VOLUME, value).apply()

    /** Whether the user has dragged the bubble to a remembered location. */
    val hasOverlayPosition: Boolean
        get() = prefs.contains(KEY_OVERLAY_X) && prefs.contains(KEY_OVERLAY_Y)

    var overlayX: Int
        get() = prefs.getInt(KEY_OVERLAY_X, 0)
        set(value) = prefs.edit().putInt(KEY_OVERLAY_X, value).apply()

    var overlayY: Int
        get() = prefs.getInt(KEY_OVERLAY_Y, 0)
        set(value) = prefs.edit().putInt(KEY_OVERLAY_Y, value).apply()

    fun saveOverlayPosition(x: Int, y: Int) {
        prefs.edit()
            .putInt(KEY_OVERLAY_X, x)
            .putInt(KEY_OVERLAY_Y, y)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "mute_button_prefs"
        private const val KEY_MUTED = "muted"
        private const val KEY_BUBBLE_ENABLED = "bubble_enabled"
        private const val KEY_OVERLAY_ENABLED_LEGACY = "overlay_enabled"
        private const val KEY_QS_TILE_ENABLED = "qs_tile_enabled"
        private const val KEY_MUSIC_VOLUME = "music_volume"
        private const val KEY_VOICE_VOLUME = "voice_volume"
        private const val KEY_SYSTEM_VOLUME = "system_volume"
        private const val KEY_OVERLAY_X = "overlay_x"
        private const val KEY_OVERLAY_Y = "overlay_y"
    }
}
