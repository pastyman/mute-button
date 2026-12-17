package com.mutebutton.overlay

import android.content.Context
import android.media.AudioManager
import android.util.Log

/**
 * Toggles microphone and speaker/media output together.
 *
 * Mic: [AudioManager.setMicrophoneMute] — public third-party API. Some OEMs ignore it
 * without RECORD_AUDIO, during active calls, or when another app holds the mic.
 *
 * Speaker/media: mutes [AudioManager.STREAM_MUSIC] plus related audible streams
 * (system / voice-call) via [AudioManager.adjustStreamVolume] ADJUST_MUTE/UNMUTE,
 * falling back to volume=0 with restore when mute flags are unsupported.
 */
class MuteController(
    context: Context,
    private val preferences: MutePreferences = MutePreferences(context)
) {

    private val audioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    val isMuted: Boolean
        get() = preferences.isMuted

    fun toggle(): Boolean {
        setMuted(!preferences.isMuted)
        return preferences.isMuted
    }

    fun setMuted(muted: Boolean) {
        if (muted) {
            muteMicrophone()
            muteStreams()
        } else {
            unmuteMicrophone()
            unmuteStreams()
        }
        preferences.isMuted = muted
    }

    /** Re-apply persisted mute after a process restart. */
    fun restorePersistedState() {
        if (preferences.isMuted) {
            muteMicrophone()
            muteStreams()
        }
    }

    private fun muteMicrophone() {
        try {
            audioManager.isMicrophoneMute = true
        } catch (t: Throwable) {
            Log.w(TAG, "Microphone mute failed", t)
        }
    }

    private fun unmuteMicrophone() {
        try {
            audioManager.isMicrophoneMute = false
        } catch (t: Throwable) {
            Log.w(TAG, "Microphone unmute failed", t)
        }
    }

    private fun muteStreams() {
        STREAMS.forEach { stream ->
            persistVolumeIfNeeded(stream)
            muteStream(stream)
        }
    }

    private fun unmuteStreams() {
        STREAMS.forEach { stream ->
            unmuteStream(stream)
        }
    }

    private fun persistVolumeIfNeeded(stream: Int) {
        val current = runCatching { audioManager.getStreamVolume(stream) }.getOrDefault(0)
        if (current <= 0) return
        when (stream) {
            AudioManager.STREAM_MUSIC -> preferences.savedMusicVolume = current
            AudioManager.STREAM_VOICE_CALL -> preferences.savedVoiceCallVolume = current
            AudioManager.STREAM_SYSTEM -> preferences.savedSystemVolume = current
        }
    }

    private fun muteStream(stream: Int) {
        try {
            audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
        } catch (t: Throwable) {
            Log.w(TAG, "ADJUST_MUTE failed for stream=$stream, falling back to volume 0", t)
            runCatching { audioManager.setStreamVolume(stream, 0, 0) }
        }
        // Ensure muted flag where supported (API 23+ path via isStreamMute).
        if (!audioManager.isStreamMute(stream)) {
            runCatching { audioManager.setStreamVolume(stream, 0, 0) }
        }
    }

    private fun unmuteStream(stream: Int) {
        try {
            audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
        } catch (t: Throwable) {
            Log.w(TAG, "ADJUST_UNMUTE failed for stream=$stream", t)
        }
        val restored = savedVolumeFor(stream)
        if (restored > 0) {
            runCatching { audioManager.setStreamVolume(stream, restored, 0) }
        } else if (audioManager.isStreamMute(stream) || audioManager.getStreamVolume(stream) == 0) {
            val fallback = (audioManager.getStreamMaxVolume(stream) / 2).coerceAtLeast(1)
            runCatching { audioManager.setStreamVolume(stream, fallback, 0) }
        }
    }

    private fun savedVolumeFor(stream: Int): Int = when (stream) {
        AudioManager.STREAM_MUSIC -> preferences.savedMusicVolume
        AudioManager.STREAM_VOICE_CALL -> preferences.savedVoiceCallVolume
        AudioManager.STREAM_SYSTEM -> preferences.savedSystemVolume
        else -> -1
    }

    companion object {
        private const val TAG = "MuteController"

        private val STREAMS = intArrayOf(
            AudioManager.STREAM_MUSIC,
            AudioManager.STREAM_SYSTEM,
            AudioManager.STREAM_VOICE_CALL
        )
    }
}
