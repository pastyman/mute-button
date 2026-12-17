package com.mutebutton.overlay

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Launch-time permission gate for Mute Button.
 * Order: notifications → record audio → overlay. Only [MainActivity] / settings
 * should start the onboarding chain — never background services alone.
 */
object AppPermissions {

    enum class Step {
        NOTIFICATIONS,
        MICROPHONE,
        OVERLAY
    }

    fun hasNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasMicrophone(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasOverlay(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun allGranted(context: Context): Boolean =
        hasNotifications(context) && hasMicrophone(context) && hasOverlay(context)

    /** Steps required on this device (notifications skipped below API 33). */
    fun requiredSteps(): List<Step> {
        val steps = mutableListOf<Step>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            steps += Step.NOTIFICATIONS
        }
        steps += Step.MICROPHONE
        steps += Step.OVERLAY
        return steps
    }

    /** Next missing step in order, or null when all granted. */
    fun nextMissing(context: Context): Step? {
        for (step in requiredSteps()) {
            val ok = when (step) {
                Step.NOTIFICATIONS -> hasNotifications(context)
                Step.MICROPHONE -> hasMicrophone(context)
                Step.OVERLAY -> hasOverlay(context)
            }
            if (!ok) return step
        }
        return null
    }

    fun stepProgress(step: Step): Pair<Int, Int> {
        val required = requiredSteps()
        val index = required.indexOf(step).let { if (it < 0) 0 else it } + 1
        return index to required.size
    }

    /**
     * After overlay is allowed: turn the draggable bubble toggle ON, persist,
     * and start [MuteOverlayService].
     */
    fun enableBubbleAfterOverlayGranted(context: Context) {
        if (!hasOverlay(context)) return
        MutePreferences(context).bubbleEnabled = true
        MuteOverlayService.start(context)
    }
}
