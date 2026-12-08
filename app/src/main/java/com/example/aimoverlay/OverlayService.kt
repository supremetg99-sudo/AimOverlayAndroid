package com.example.aimoverlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private lateinit var displayManager: DisplayManager
    private var crosshairView: CrosshairView? = null
    private var overlayParams: WindowManager.LayoutParams? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == windowManager.defaultDisplay.displayId) {
                // Games can switch display mode / orientation after launch. Re-anchor
                // the overlay to the physical display center instead of the app content area.
                applySavedConfigAndPosition()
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
            applySavedConfigAndPosition()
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
        // With TOP|LEFT gravity, x/y are absolute offsets from the full-screen
        // origin. This avoids CENTER gravity being recalculated against changing
        // system-bar / immersive-game insets.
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
            size,
            size,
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

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applySavedConfigAndPosition()
    }

    private fun removeOverlay() {
        crosshairView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: IllegalArgumentException) {
            }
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
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("Aim Overlay 正在运行")
            .setContentText("FPS 准星已显示 · 点击停止可关闭悬浮层")
            .setContentIntent(openApp)
            .setOngoing(true)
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
        private const val CHANNEL_ID = "aim_overlay_channel"
        private const val NOTIFICATION_ID = 501
    }
}
