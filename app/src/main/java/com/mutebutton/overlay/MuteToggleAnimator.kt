package com.mutebutton.overlay

import android.animation.AnimatorSet
import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import androidx.core.content.ContextCompat

/**
 * Two–three intentional motions on mute toggle:
 * 1) quick scale dip
 * 2) icon crossfade
 * 3) background color transition
 *
 * Keeps the control glanceable at nav-bar size without noisy effects.
 */
class MuteToggleAnimator(
    private val root: View,
    private val iconUnmuted: ImageView,
    private val iconMuted: ImageView
) {

    private var running: AnimatorSet? = null
    private var displayedMuted: Boolean? = null

    fun apply(muted: Boolean, animate: Boolean) {
        if (displayedMuted == muted) return
        running?.cancel()

        val context = root.context
        val unmutedFill = ContextCompat.getColor(context, R.color.overlay_unmuted_fill)
        val mutedFill = ContextCompat.getColor(context, R.color.overlay_muted_fill)
        val unmutedStroke = ContextCompat.getColor(context, R.color.overlay_unmuted_stroke)
        val mutedStroke = ContextCompat.getColor(context, R.color.overlay_muted_stroke)

        root.contentDescription = context.getString(
            if (muted) R.string.muted else R.string.unmuted
        )

        if (!animate || displayedMuted == null) {
            setIcons(muted, unmutedAlpha = if (muted) 0f else 1f, mutedAlpha = if (muted) 1f else 0f)
            setBackgroundColors(
                fill = if (muted) mutedFill else unmutedFill,
                stroke = if (muted) mutedStroke else unmutedStroke
            )
            root.scaleX = 1f
            root.scaleY = 1f
            root.alpha = 1f
            displayedMuted = muted
            return
        }

        val fromMuted = displayedMuted == true
        val startFill = if (fromMuted) mutedFill else unmutedFill
        val endFill = if (muted) mutedFill else unmutedFill
        val startStroke = if (fromMuted) mutedStroke else unmutedStroke
        val endStroke = if (muted) mutedStroke else unmutedStroke

        // Ensure both icons are ready for crossfade.
        iconUnmuted.visibility = View.VISIBLE
        iconMuted.visibility = View.VISIBLE
        iconUnmuted.alpha = if (fromMuted) 0f else 1f
        iconMuted.alpha = if (fromMuted) 1f else 0f

        val scaleDown = ObjectAnimator.ofFloat(root, View.SCALE_X, 1f, 0.86f).apply {
            duration = SCALE_DOWN_MS
        }
        val scaleDownY = ObjectAnimator.ofFloat(root, View.SCALE_Y, 1f, 0.86f).apply {
            duration = SCALE_DOWN_MS
        }

        val fadeOut = ObjectAnimator.ofFloat(
            if (fromMuted) iconMuted else iconUnmuted,
            View.ALPHA,
            1f,
            0f
        ).apply { duration = CROSSFADE_MS }

        val fadeIn = ObjectAnimator.ofFloat(
            if (muted) iconMuted else iconUnmuted,
            View.ALPHA,
            0f,
            1f
        ).apply { duration = CROSSFADE_MS }

        val colorAnim = ValueAnimator.ofObject(ArgbEvaluator(), startFill, endFill).apply {
            duration = COLOR_MS
            addUpdateListener { anim ->
                val fill = anim.animatedValue as Int
                val fraction = anim.animatedFraction
                val stroke = blendArgb(startStroke, endStroke, fraction)
                setBackgroundColors(fill, stroke)
            }
        }

        val scaleUp = ObjectAnimator.ofFloat(root, View.SCALE_X, 0.86f, 1f).apply {
            duration = SCALE_UP_MS
        }
        val scaleUpY = ObjectAnimator.ofFloat(root, View.SCALE_Y, 0.86f, 1f).apply {
            duration = SCALE_UP_MS
        }

        val set = AnimatorSet().apply {
            interpolator = AccelerateDecelerateInterpolator()
            play(scaleDown).with(scaleDownY).with(fadeOut).with(fadeIn).with(colorAnim)
            play(scaleUp).with(scaleUpY).after(scaleDown)
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    setIcons(
                        muted,
                        unmutedAlpha = if (muted) 0f else 1f,
                        mutedAlpha = if (muted) 1f else 0f
                    )
                    setBackgroundColors(endFill, endStroke)
                    root.scaleX = 1f
                    root.scaleY = 1f
                    displayedMuted = muted
                    running = null
                }

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    // Keep displayedMuted as the target so a follow-up toggle stays consistent.
                    running = null
                }
            })
        }
        running = set
        displayedMuted = muted
        set.start()
    }

    private fun setIcons(muted: Boolean, unmutedAlpha: Float, mutedAlpha: Float) {
        iconUnmuted.alpha = unmutedAlpha
        iconMuted.alpha = mutedAlpha
        iconUnmuted.visibility = if (muted) View.INVISIBLE else View.VISIBLE
        iconMuted.visibility = if (muted) View.VISIBLE else View.INVISIBLE
    }

    private fun setBackgroundColors(fill: Int, stroke: Int) {
        val drawable = (root.background?.mutate() as? GradientDrawable)
            ?: GradientDrawable().also {
                it.shape = GradientDrawable.OVAL
                root.background = it
            }
        drawable.setColor(fill)
        val strokePx = (2f * root.resources.displayMetrics.density).toInt().coerceAtLeast(2)
        drawable.setStroke(strokePx, stroke)
    }

    private fun blendArgb(start: Int, end: Int, fraction: Float): Int {
        return ArgbEvaluator().evaluate(fraction, start, end) as Int
    }

    companion object {
        private const val SCALE_DOWN_MS = 90L
        private const val SCALE_UP_MS = 140L
        private const val CROSSFADE_MS = 160L
        private const val COLOR_MS = 180L
    }
}
