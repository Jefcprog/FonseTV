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
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.ServiceCompat
import com.minimaltv.launcher.data.model.OverlayCorner
import com.minimaltv.launcher.data.system.LiveNetworkMonitor
import com.minimaltv.launcher.data.system.SystemStatsProvider

/**
 * Superposición flotante ultraligera (< 1 MB) con fondo oscuro ligeramente transparente
 * que muestra RAM, Almacenamiento y velocidad de Red en tiempo real (Mbps) incluso encima
 * de Netflix, Disney+, YouTube o juegos, sin robar nunca el foco del control remoto.
 */
class SystemStatsOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var rootView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var ramValueText: TextView? = null
    private var ramBarFill: View? = null
    private var storageValueText: TextView? = null
    private var storageBarFill: View? = null
    private var networkValueText: TextView? = null

    private val handler = Handler(Looper.getMainLooper())
    private val refreshRunnable = object : Runnable {
        override fun run() {
            updateStatsUi()
            handler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        LiveNetworkMonitor.start()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground()

        val cornerName = intent?.getStringExtra(EXTRA_CORNER) ?: OverlayCorner.TOP_END.name
        val corner = runCatching { OverlayCorner.valueOf(cornerName) }.getOrDefault(OverlayCorner.TOP_END)

        if (rootView == null) {
            attachOverlay(corner)
        } else {
            updateOverlayPosition(corner)
        }

        isRunning = true
        handler.removeCallbacks(refreshRunnable)
        handler.post(refreshRunnable)

        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacks(refreshRunnable)
        rootView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        rootView = null
        super.onDestroy()
    }

    private fun startAsForeground() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Monitor de sistema Fonse TV",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            setShowBadge(false)
            description = "Muestra RAM, almacenamiento y red en superposición sobre otras aplicaciones."
        }
        manager.createNotificationChannel(channel)

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Fonse TV · Monitor activo")
            .setContentText("Superposición de RAM, almacenamiento y red (Mbps)")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setOngoing(true)
            .build()

        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    private fun attachOverlay(corner: OverlayCorner) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padH = dp(14)
            val padV = dp(10)
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                // Negro ligeramente transparente (~80 % opacidad) + borde gris grafito para máxima legibilidad
                setColor(Color.argb(204, 9, 9, 12))
                setStroke(dp(1), Color.argb(210, 63, 63, 70))
            }
        }

        // Cabecera compacta: indicador rojo + "FONSE TV"
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E50914"))
            }
        }
        headerRow.addView(dot, LinearLayout.LayoutParams(dp(7), dp(7)).apply {
            marginEnd = dp(6)
        })
        val headerTitle = TextView(this).apply {
            text = "FONSE TV · SISTEMA"
            setTextColor(Color.parseColor("#F4F4F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        headerRow.addView(headerTitle)
        container.addView(headerRow)

        // Bloque RAM
        val ramText = TextView(this).apply {
            setTextColor(Color.parseColor("#F4F4F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        ramValueText = ramText
        container.addView(ramText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })

        val (ramTrack, ramFill) = createMiniBar(Color.parseColor("#E50914"))
        ramBarFill = ramFill
        container.addView(ramTrack, LinearLayout.LayoutParams(dp(224), dp(4)).apply {
            topMargin = dp(3)
        })

        // Bloque Almacenamiento
        val storageText = TextView(this).apply {
            setTextColor(Color.parseColor("#D4D4D8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        storageValueText = storageText
        container.addView(storageText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(7) })

        val (storageTrack, storageFill) = createMiniBar(Color.parseColor("#A1A1AA"))
        storageBarFill = storageFill
        container.addView(storageTrack, LinearLayout.LayoutParams(dp(224), dp(4)).apply {
            topMargin = dp(3)
        })

        // Bloque Red en tiempo real (Mbps)
        val netText = TextView(this).apply {
            setTextColor(Color.parseColor("#F4F4F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        networkValueText = netText
        container.addView(netText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = corner.toGravity()
            x = dp(24)
            y = dp(20)
        }

        layoutParams = params
        rootView = container
        runCatching { windowManager?.addView(container, params) }
    }

    private fun updateOverlayPosition(corner: OverlayCorner) {
        val params = layoutParams ?: return
        val view = rootView ?: return
        params.gravity = corner.toGravity()
        runCatching { windowManager?.updateViewLayout(view, params) }
    }

    private fun createMiniBar(fillColor: Int): Pair<FrameLayout, View> {
        val track = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(4).toFloat()
                setColor(Color.argb(140, 63, 63, 70))
            }
        }
        val fill = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(4).toFloat()
                setColor(fillColor)
            }
        }
        track.addView(fill, FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT))
        return track to fill
    }

    private fun updateStatsUi() {
        val stats = SystemStatsProvider.capture(this)
        ramValueText?.text = "RAM  ${SystemStatsProvider.formatSize(stats.ramUsedBytes)} / " +
            "${SystemStatsProvider.formatSize(stats.ramTotalBytes)} (${stats.ramUsedPercent}%)"
        storageValueText?.text = "ALM  ${SystemStatsProvider.formatSize(stats.storageUsedBytes)} / " +
            "${SystemStatsProvider.formatSize(stats.storageTotalBytes)} (${stats.storageUsedPercent}%)"
        networkValueText?.text = "${stats.networkLabel.uppercase()}  ↓ ${SystemStatsProvider.formatMbps(stats.downloadMbps)}  ↑ ${SystemStatsProvider.formatMbps(stats.uploadMbps)}"

        val maxBarPx = dp(224)
        ramBarFill?.layoutParams = FrameLayout.LayoutParams(
            (maxBarPx * stats.ramUsedPercent) / 100,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        storageBarFill?.layoutParams = FrameLayout.LayoutParams(
            (maxBarPx * stats.storageUsedPercent) / 100,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
    }

    private fun OverlayCorner.toGravity(): Int = when (this) {
        OverlayCorner.TOP_END -> Gravity.TOP or Gravity.END
        OverlayCorner.TOP_START -> Gravity.TOP or Gravity.START
        OverlayCorner.BOTTOM_END -> Gravity.BOTTOM or Gravity.END
        OverlayCorner.BOTTOM_START -> Gravity.BOTTOM or Gravity.START
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    companion object {
        private const val CHANNEL_ID = "fonse_tv_stats_overlay"
        private const val NOTIFICATION_ID = 4102
        private const val REFRESH_INTERVAL_MS = 1500L

        @Volatile
        var isRunning: Boolean = false
            private set

        const val ACTION_START = "com.minimaltv.launcher.overlay.START"
        const val ACTION_STOP = "com.minimaltv.launcher.overlay.STOP"
        const val EXTRA_CORNER = "extra_corner"

        fun start(context: Context, corner: OverlayCorner) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, SystemStatsOverlayService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_CORNER, corner.name)
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, SystemStatsOverlayService::class.java).apply {
                action = ACTION_STOP
            }
            context.stopService(intent)
        }
    }
}
