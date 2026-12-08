package com.example.aimoverlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private lateinit var displayManager: DisplayManager
    private var crosshairView: CrosshairView? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var controlView: FrameLayout? = null
    private var controlParams: WindowManager.LayoutParams? = null
    private var controlExpanded = false
    private val controlHandler = Handler(Looper.getMainLooper())
    private val autoCollapseTask = Runnable { setControlExpanded(false) }
    private val autoHideHandleTask = Runnable { if (!controlExpanded) controlView?.visibility = View.GONE }
    private var positionStepDp = 1

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == windowManager.defaultDisplay.displayId) {
                applySavedConfigAndPosition()
                repositionControl()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        displayManager = getSystemService(DISPLAY_SERVICE) as DisplayManager
        displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                removeOverlay()
                CrosshairConfig.setEnabled(this, false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                applySavedConfigAndPosition()
                return START_STICKY
            }
        }

        if (!Settings.canDrawOverlays(this)) {
            CrosshairConfig.setEnabled(this, false)
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        startForeground(NOTIFICATION_ID, notification)
        try {
            ensureOverlay()
            ensureControlOverlay()
            applySavedConfigAndPosition()
            if (intent?.action == ACTION_SHOW_CONTROL) {
                showControlEntry()
            } else {
                scheduleHandleAutoHide(5_000L)
            }
            CrosshairConfig.setEnabled(this, true)
        } catch (_: SecurityException) {
            CrosshairConfig.setEnabled(this, false)
            removeOverlay()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        } catch (_: WindowManager.BadTokenException) {
            CrosshairConfig.setEnabled(this, false)
            removeOverlay()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun displaySize(): Point {
        val size = Point()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealSize(size)
        return size
    }

    private fun applySavedConfigAndPosition() {
        val latest = CrosshairConfig.load(this)
        val view = crosshairView ?: return
        view.config = latest
        val params = overlayParams ?: return
        val screen = displaySize()
        val density = resources.displayMetrics.density
        val viewSize = params.width
        // TOP|LEFT anchors the crosshair to the physical display, independent of game insets.
        params.x = (screen.x / 2f - viewSize / 2f + latest.offsetXDp * density).toInt()
        params.y = (screen.y / 2f - viewSize / 2f + latest.offsetYDp * density).toInt()
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            // The view may be between removal and recreation.
        }
    }

    private fun ensureOverlay() {
        if (crosshairView != null) return
        val currentConfig = CrosshairConfig.load(this)
        val density = resources.displayMetrics.density
        val size = (160f * density).toInt()
        val screen = displaySize()
        val view = CrosshairView(this).apply { config = currentConfig }
        val params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            alpha = 0.8f
            x = (screen.x / 2f - size / 2f + currentConfig.offsetXDp * density).toInt()
            y = (screen.y / 2f - size / 2f + currentConfig.offsetYDp * density).toInt()
        }
        windowManager.addView(view, params)
        crosshairView = view
        overlayParams = params
    }

    /**
     * A separate touchable overlay is used for the in-game D-pad. The crosshair
     * itself remains NOT_TOUCHABLE, so only the small control panel intercepts touches.
     */
    private fun ensureControlOverlay() {
        if (controlView != null) return
        val panelSize = dp(176)
        val handleSize = dp(48)
        val panel = FrameLayout(this).apply {
            background = rounded(Color.argb(218, 18, 25, 34), 88f)
            clipChildren = false
            clipToPadding = false
        }

        fun addDirection(label: String, gravity: Int, dx: Int, dy: Int) {
            val button = controlButton(label, 1).apply {
                contentDescription = when (label) {
                    "↑" -> "准星向上移动"
                    "↓" -> "准星向下移动"
                    "←" -> "准星向左移动"
                    else -> "准星向右移动"
                }
            }
            attachNudge(button, dx, dy)
            val lp = FrameLayout.LayoutParams(dp(48), dp(48), gravity)
            when (gravity) {
                Gravity.TOP or Gravity.CENTER_HORIZONTAL -> lp.topMargin = dp(8)
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL -> lp.bottomMargin = dp(8)
                Gravity.CENTER_VERTICAL or Gravity.LEFT -> lp.leftMargin = dp(8)
                Gravity.CENTER_VERTICAL or Gravity.RIGHT -> lp.rightMargin = dp(8)
            }
            panel.addView(button, lp)
        }

        addDirection("↑", Gravity.TOP or Gravity.CENTER_HORIZONTAL, 0, -1)
        addDirection("↓", Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, 1)
        addDirection("←", Gravity.CENTER_VERTICAL or Gravity.LEFT, -1, 0)
        addDirection("→", Gravity.CENTER_VERTICAL or Gravity.RIGHT, 1, 0)

        val reset = controlButton("归中", 11).apply {
            contentDescription = "将准星恢复到屏幕中心"
            setOnClickListener {
                setCrosshairPosition(0, 0)
                scheduleAutoCollapse()
            }
        }
        panel.addView(reset, FrameLayout.LayoutParams(dp(52), dp(42), Gravity.CENTER))

        val close = TextView(this).apply {
            text = "收起 ×"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(Color.argb(235, 86, 101, 118), 18f)
            isClickable = true
            isFocusable = false
            setOnClickListener { hideControlEntry() }
            contentDescription = "关闭准星调节悬浮入口"
        }
        panel.addView(close, FrameLayout.LayoutParams(dp(64), dp(40), Gravity.TOP or Gravity.RIGHT).apply {
            topMargin = dp(6); rightMargin = dp(6)
        })

        val handle = TextView(this).apply {
            text = "⊕"
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(130, 247, 166))
            background = rounded(Color.argb(230, 18, 25, 34), 28f)
            setOnClickListener { setControlExpanded(true) }
            contentDescription = "打开准星位置调节轮盘"
        }
        val root = FrameLayout(this)
        root.addView(panel, FrameLayout.LayoutParams(panelSize, panelSize))
        root.addView(handle, FrameLayout.LayoutParams(handleSize, handleSize))
        panel.visibility = View.GONE

        val params = WindowManager.LayoutParams(
            handleSize, handleSize,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.RIGHT
            x = dp(18)
            y = dp(92)
        }
        windowManager.addView(root, params)
        controlView = root
        controlParams = params
        scheduleHandleAutoHide(5_000L)
    }

    private fun controlButton(label: String, textSize: Int): TextView = TextView(this).apply {
        text = label
        this.textSize = textSize.toFloat()
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = rounded(Color.argb(235, 48, 61, 74), 26f)
        isClickable = true
        isFocusable = false
    }

    private fun rounded(color: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp.toInt()).toFloat() }

    private fun attachNudge(button: View, dx: Int, dy: Int) {
        var repeated = false
        val repeatTask = object : Runnable {
            override fun run() {
                repeated = true
                nudgeCrosshair(dx, dy)
                controlHandler.postDelayed(this, 90L)
            }
        }
        button.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    controlHandler.removeCallbacks(autoCollapseTask)
                    repeated = false
                    controlHandler.postDelayed(repeatTask, 380L)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    controlHandler.removeCallbacks(repeatTask)
                    if (!repeated && event.action == MotionEvent.ACTION_UP) nudgeCrosshair(dx, dy)
                    if (event.action == MotionEvent.ACTION_UP) {
                        view.performClick()
                        scheduleAutoCollapse()
                    }
                    true
                }
                else -> true
            }
        }
    }

    private fun nudgeCrosshair(dx: Int, dy: Int) {
        val current = CrosshairConfig.load(this)
        setCrosshairPosition(
            (current.offsetXDp + dx * positionStepDp).coerceIn(-500, 500),
            (current.offsetYDp + dy * positionStepDp).coerceIn(-500, 500)
        )
    }

    private fun setCrosshairPosition(xDp: Int, yDp: Int) {
        CrosshairConfig.savePosition(this, xDp, yDp, commitImmediately = false)
        applySavedConfigAndPosition()
    }

    private fun setControlExpanded(expanded: Boolean) {
        val root = controlView ?: return
        val params = controlParams ?: return
        if (controlExpanded == expanded) return
        controlExpanded = expanded
        val panel = root.getChildAt(0)
        val handle = root.getChildAt(1)
        if (expanded) {
            panel.visibility = View.VISIBLE
            handle.visibility = View.GONE
            params.width = dp(176)
            params.height = dp(176)
            controlHandler.removeCallbacks(autoHideHandleTask)
            root.visibility = View.VISIBLE
            scheduleAutoCollapse()
        } else {
            controlHandler.removeCallbacks(autoCollapseTask)
            panel.visibility = View.GONE
            handle.visibility = View.VISIBLE
            params.width = dp(48)
            params.height = dp(48)
            scheduleHandleAutoHide(2_000L)
        }
        try {
            windowManager.updateViewLayout(root, params)
        } catch (_: IllegalArgumentException) { }
    }

    /** Collapse the D-pad after inactivity, then hide its launcher handle. */
    private fun scheduleAutoCollapse() {
        controlHandler.removeCallbacks(autoCollapseTask)
        if (controlExpanded) controlHandler.postDelayed(autoCollapseTask, 8_000L)
    }

    private fun scheduleHandleAutoHide(delayMs: Long) {
        controlHandler.removeCallbacks(autoHideHandleTask)
        if (!controlExpanded) controlHandler.postDelayed(autoHideHandleTask, delayMs)
    }

    private fun showControlEntry() {
        val root = controlView ?: return
        controlHandler.removeCallbacks(autoHideHandleTask)
        root.visibility = View.VISIBLE
        if (controlExpanded) setControlExpanded(false)
        scheduleHandleAutoHide(8_000L)
    }

    private fun hideControlEntry() {
        if (controlExpanded) setControlExpanded(false)
        controlHandler.removeCallbacks(autoHideHandleTask)
        controlHandler.removeCallbacks(autoCollapseTask)
        controlView?.visibility = View.GONE
    }

    private fun repositionControl() {
        val params = controlParams ?: return
        try {
            windowManager.updateViewLayout(controlView, params)
        } catch (_: IllegalArgumentException) { }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applySavedConfigAndPosition()
        repositionControl()
    }

    private fun removeOverlay() {
        controlView?.let {
            controlHandler.removeCallbacksAndMessages(null)
            try { windowManager.removeView(it) } catch (_: IllegalArgumentException) { }
        }
        controlView = null
        controlParams = null
        controlExpanded = false

        crosshairView?.let {
            try { windowManager.removeView(it) } catch (_: IllegalArgumentException) { }
        }
        crosshairView = null
        overlayParams = null
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "准星悬浮", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "显示准星正在运行的状态"
                    setShowBadge(false)
                }
            )
        }
        val openApp = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val showControl = PendingIntent.getService(
            this, 3, Intent(this, OverlayService::class.java).setAction(ACTION_SHOW_CONTROL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("Aim Overlay 正在运行")
            .setContentText("游戏内可通过悬浮轮盘微调准星位置")
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_edit, "显示调节入口", showControl)
            .addAction(android.R.drawable.ic_media_pause, "停止准星", stop)
            .build()
    }

    override fun onDestroy() {
        displayManager.unregisterDisplayListener(displayListener)
        removeOverlay()
        CrosshairConfig.setEnabled(this, false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.example.aimoverlay.ACTION_STOP"
        const val ACTION_UPDATE = "com.example.aimoverlay.ACTION_UPDATE"
        const val ACTION_SHOW_CONTROL = "com.example.aimoverlay.ACTION_SHOW_CONTROL"
        private const val CHANNEL_ID = "aim_overlay_channel"
        private const val NOTIFICATION_ID = 501
    }
}
