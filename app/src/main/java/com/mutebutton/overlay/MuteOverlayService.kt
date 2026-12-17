package com.mutebutton.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.ImageView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
/**
 * Foreground service hosting an always-available TYPE_APPLICATION_OVERLAY mute
 * bubble. Tap toggles mute; drag moves the bubble (Messenger-style). Position is
 * persisted and restored across restarts. Mute state stays in sync with the
 * Quick Settings tile via [MuteStateHub].
 *
 * Must not add the overlay window without [Settings.canDrawOverlays] — that throws
 * and kills the process (including MainActivity on the same UID).
 */
class MuteOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var preferences: MutePreferences
    private lateinit var muteController: MuteController

    private var overlayView: View? = null
    private var muteControlRoot: View? = null
    private var toggleAnimator: MuteToggleAnimator? = null
    private var overlayParams: WindowManager.LayoutParams? = null

    private var isDragging = false
    private var touchSlop = 0
    private var downRawX = 0f
    private var downRawY = 0f
    private var downParamX = 0
    private var downParamY = 0
    private var muteReceiverRegistered = false

    private val muteChangedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != MuteStateHub.ACTION_MUTE_CHANGED) return
            val muted = intent.getBooleanExtra(
                MuteStateHub.EXTRA_MUTED,
                preferences.isMuted
            )
            applyMute(muted, animate = true)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        preferences = MutePreferences(this)
        muteController = MuteController(this, preferences)
        muteController.restorePersistedState()
        touchSlop = ViewConfiguration.get(this).scaledTouchSlop

        if (!Settings.canDrawOverlays(this)) {
            Log.e(TAG, "SYSTEM_ALERT_WINDOW not granted — refusing to start overlay service")
            // Still enter foreground briefly so startForegroundService is satisfied, then stop.
            startAsForeground()
            stopSelf()
            return
        }

        startAsForeground()
        if (!showOverlay()) {
            stopSelf()
            return
        }
        registerMuteReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                val muted = MuteStateHub.toggle(this)
                applyMute(muted, animate = true)
            }
        }
        // If we refused overlay setup in onCreate, stay non-sticky.
        if (overlayView == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Re-clamp after rotation / size change; keep saved position when possible.
        layoutOverlay(preferSaved = true)
    }

    override fun onDestroy() {
        unregisterMuteReceiver()
        removeOverlay()
        super.onDestroy()
    }

    private fun registerMuteReceiver() {
        if (muteReceiverRegistered) return
        val filter = IntentFilter(MuteStateHub.ACTION_MUTE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(muteChangedReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(muteChangedReceiver, filter)
        }
        muteReceiverRegistered = true
    }

    private fun unregisterMuteReceiver() {
        if (!muteReceiverRegistered) return
        runCatching { unregisterReceiver(muteChangedReceiver) }
        muteReceiverRegistered = false
    }

    private fun startAsForeground() {
        val channelId = "mute_overlay"
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    getString(R.string.mute_notification_channel),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }

        val openSettings = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_SHOW_SETTINGS, true)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle(getString(R.string.mute_notification_title))
            .setContentText(getString(R.string.mute_notification_text))
            .setSmallIcon(R.drawable.ic_volume_on)
            .setContentIntent(openSettings)
            .setOngoing(true)
            .setSilent(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    /** @return false if the overlay window could not be attached. */
    private fun showOverlay(): Boolean {
        if (overlayView != null) return true
        if (!Settings.canDrawOverlays(this)) {
            Log.e(TAG, "showOverlay aborted — overlay permission missing")
            return false
        }

        val root = LayoutInflater.from(this).inflate(R.layout.overlay_mute_button_compact, null)
        val control = root.findViewById<View>(R.id.muteControlRoot) ?: root
        val iconOn = root.findViewById<ImageView>(R.id.iconUnmuted)
        val iconOff = root.findViewById<ImageView>(R.id.iconMuted)
        bindDragAndTap(control)

        val size = buttonSizePx()
        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        return try {
            windowManager.addView(root, params)
            overlayView = root
            muteControlRoot = control
            toggleAnimator = MuteToggleAnimator(control, iconOn, iconOff)
            overlayParams = params
            applyMute(muteController.isMuted, animate = false)
            layoutOverlay(preferSaved = true)
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to add overlay window", t)
            false
        }
    }

    /**
     * Messenger-style: movement beyond touch slop becomes a drag; otherwise UP
     * is a mute toggle. Drag end persists X/Y.
     */
    private fun bindDragAndTap(control: View) {
        control.isClickable = true
        control.isFocusable = true
        control.setOnClickListener {
            // Accessibility / keyboard activation path.
            if (!isDragging) onMuteTapped("click")
        }
        control.setOnTouchListener { _, event ->
            val params = overlayParams ?: return@setOnTouchListener false
            val view = overlayView ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isDragging = false
                    downRawX = event.rawX
                    downRawY = event.rawY
                    downParamX = params.x
                    downParamY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!isDragging) {
                        if (dx * dx + dy * dy > touchSlop * touchSlop) {
                            isDragging = true
                        } else {
                            return@setOnTouchListener true
                        }
                    }
                    val bounds = positionBounds()
                    val (x, y) = OverlayPosition.clamp(
                        (downParamX + dx.toInt()),
                        (downParamY + dy.toInt()),
                        bounds
                    )
                    params.x = x
                    params.y = y
                    runCatching { windowManager.updateViewLayout(view, params) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isDragging) {
                        val bounds = positionBounds()
                        val (x, y) = OverlayPosition.clamp(params.x, params.y, bounds)
                        params.x = x
                        params.y = y
                        runCatching { windowManager.updateViewLayout(view, params) }
                        preferences.saveOverlayPosition(x, y)
                        Log.i(TAG, "overlay dragged to x=$x y=$y")
                        isDragging = false
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        onMuteTapped("tap")
                    } else {
                        isDragging = false
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun onMuteTapped(source: String) {
        // Hub updates audio/prefs and notifies the QS tile; local UI refreshes via
        // the mute-changed broadcast (and immediately below for snappy feedback).
        val muted = MuteStateHub.toggle(this)
        Log.i(TAG, "mute toggle via $source → muted=$muted")
        applyMute(muted, animate = true)
    }

    /**
     * @param preferSaved restore SharedPreferences position when present; otherwise
     * default just outside the nav inset (first launch).
     */
    private fun layoutOverlay(preferSaved: Boolean) {
        if (isDragging) return
        val view = overlayView ?: return
        val params = overlayParams ?: return

        view.visibility = View.VISIBLE
        val size = buttonSizePx()
        params.width = size
        params.height = size

        val bounds = positionBounds()
        val (x, y) = if (preferSaved && preferences.hasOverlayPosition) {
            OverlayPosition.clamp(preferences.overlayX, preferences.overlayY, bounds)
        } else {
            defaultDockPosition(bounds)
        }

        params.x = x
        params.y = y
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun defaultDockPosition(bounds: OverlayPosition.Bounds): Pair<Int, Int> {
        val (x, y) = NavBarGeometry.position(
            edge = NavBarGeometry.primaryEdge(bounds.nav),
            insets = bounds.nav,
            width = bounds.width,
            height = bounds.height,
            size = bounds.size,
            edgePadding = bounds.edgePadding
        )
        return OverlayPosition.clamp(x, y, bounds)
    }

    private fun positionBounds(): OverlayPosition.Bounds {
        val display = displayBounds()
        val edgePad = (4 * resources.displayMetrics.density).toInt()
        return OverlayPosition.Bounds(
            width = display.width(),
            height = display.height(),
            size = buttonSizePx(),
            edgePadding = edgePad,
            nav = readDockInsets(),
            statusBarHeight = statusBarHeightPx()
        )
    }

    private fun readDockInsets(): NavBarGeometry.NavInsets {
        val approxBottom = (48 * resources.displayMetrics.density).toInt()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.currentWindowMetrics
            val platform = metrics.windowInsets.getInsets(WindowInsets.Type.navigationBars())
            var insets = NavBarGeometry.NavInsets(
                platform.left, platform.top, platform.right, platform.bottom
            )
            if (!insets.hasSize) {
                insets = NavBarGeometry.NavInsets(0, 0, 0, approxBottom)
            }
            return insets
        }

        @Suppress("DEPRECATION")
        val real = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(real)
        @Suppress("DEPRECATION")
        val usable = Rect()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRectSize(usable)

        val bottom = (real.heightPixels - usable.height()).coerceAtLeast(0)
        val right = (real.widthPixels - usable.width()).coerceAtLeast(0)
        return when {
            bottom >= right && bottom > 0 -> NavBarGeometry.NavInsets(0, 0, 0, bottom)
            right > 0 -> NavBarGeometry.NavInsets(0, 0, right, 0)
            else -> NavBarGeometry.NavInsets(0, 0, 0, approxBottom)
        }
    }

    private fun statusBarHeightPx(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val top = windowManager.currentWindowMetrics.windowInsets
                .getInsets(WindowInsets.Type.statusBars()).top
            if (top > 0) return top
        }
        val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resId > 0) resources.getDimensionPixelSize(resId) else 0
    }

    private fun displayBounds(): Rect {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Rect(windowManager.currentWindowMetrics.bounds)
        } else {
            @Suppress("DEPRECATION")
            val real = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(real)
            Rect(0, 0, real.widthPixels, real.heightPixels)
        }
    }

    private fun buttonSizePx(): Int = (48 * resources.displayMetrics.density).toInt()

    private fun applyMute(muted: Boolean, animate: Boolean = true) {
        toggleAnimator?.apply(muted, animate)
    }

    private fun removeOverlay() {
        val view = overlayView ?: return
        runCatching { windowManager.removeView(view) }
        overlayView = null
        muteControlRoot = null
        toggleAnimator = null
        overlayParams = null
        isDragging = false
    }

    companion object {
        private const val TAG = "MuteOverlayService"
        const val ACTION_STOP = "com.mutebutton.overlay.action.STOP"
        const val ACTION_TOGGLE_MUTE = "com.mutebutton.overlay.action.TOGGLE_MUTE"
        private const val NOTIFICATION_ID = 42

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) {
                Log.w(TAG, "start() skipped — SYSTEM_ALERT_WINDOW not granted")
                return
            }
            ContextCompat.startForegroundService(
                context,
                Intent(context, MuteOverlayService::class.java)
            )
        }

        /**
         * Use [Context.stopService] — never [Context.startService] with a stop action.
         * Starting the service just to stop it still runs [onCreate], which used to
         * crash when overlay permission was missing (fresh install / settings open).
         */
        fun stop(context: Context) {
            context.stopService(Intent(context, MuteOverlayService::class.java))
        }
    }
}
