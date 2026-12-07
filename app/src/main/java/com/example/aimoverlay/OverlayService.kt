package com.example.aimoverlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private var crosshairView: CrosshairView? = null
    private var overlayParams: WindowManager.LayoutParams? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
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

    private fun applySavedConfigAndPosition() {
        val latest = CrosshairConfig.load(this)
        val view = crosshairView ?: return
        view.config = latest
        val params = overlayParams ?: return
        params.x = (latest.offsetXDp * resources.displayMetrics.density).toInt()
        params.y = (latest.offsetYDp * resources.displayMetrics.density).toInt()
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun ensureOverlay() {
        if (crosshairView != null) return
        val currentConfig = CrosshairConfig.load(this)
        val view = CrosshairView(this).apply { config = currentConfig }
        val size = (160f * resources.displayMetrics.density).toInt()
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
            gravity = Gravity.CENTER
            alpha = 0.8f
            x = (currentConfig.offsetXDp * resources.displayMetrics.density).toInt()
            y = (currentConfig.offsetYDp * resources.displayMetrics.density).toInt()
        }
        windowManager.addView(view, params)
        crosshairView = view
        overlayParams = params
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
