package com.minimaltv.launcher.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import androidx.core.app.ServiceCompat
import com.minimaltv.launcher.data.model.NightModeLevel

/**
 * Filtro nocturno cálido y atenuador ultraligero (< 0.2 MB RAM) sobre cualquier app.
 * No intercepta foco ni toques (FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE) y no altera drivers
 * de imagen AiPQ, HDR ni 144 Hz del televisor.
 */
class NightModeOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var filterView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val levelName = intent?.getStringExtra(EXTRA_LEVEL) ?: NightModeLevel.OFF.name
        val level = runCatching { NightModeLevel.valueOf(levelName) }.getOrDefault(NightModeLevel.OFF)

        if (level == NightModeLevel.OFF || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground(level)
        applyFilter(level)
        currentLevel = level
        return START_STICKY
    }

    private fun startAsForeground(level: NightModeLevel) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Modo Noche Fonse TV",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Fonse TV · Modo Noche (${level.labelEs})")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()

        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    private fun applyFilter(level: NightModeLevel) {
        // Tinte cálido oscuro que atenúa blancos intensos sin levantar los negros puros
        val tintColor = Color.argb(level.overlayAlpha, 28, 12, 0)
        val existing = filterView
        if (existing != null) {
            existing.setBackgroundColor(tintColor)
            return
        }

        val view = View(this).apply {
            setBackgroundColor(tintColor)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        filterView = view
        runCatching { windowManager?.addView(view, params) }
    }

    override fun onDestroy() {
        currentLevel = NightModeLevel.OFF
        filterView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        filterView = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "fonse_tv_night_mode"
        private const val NOTIFICATION_ID = 4104
        private const val EXTRA_LEVEL = "extra_night_level"

        @Volatile
        var currentLevel: NightModeLevel = NightModeLevel.OFF
            private set

        fun apply(context: Context, level: NightModeLevel) {
            if (level == NightModeLevel.OFF || !Settings.canDrawOverlays(context)) {
                context.stopService(Intent(context, NightModeOverlayService::class.java))
                return
            }
            val intent = Intent(context, NightModeOverlayService::class.java).apply {
                putExtra(EXTRA_LEVEL, level.name)
            }
            context.startForegroundService(intent)
        }
    }
}
