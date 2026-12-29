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
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.ServiceCompat
import coil.Coil
import coil.request.ImageRequest
import com.minimaltv.launcher.FonseTvApplication
import com.minimaltv.launcher.R
import com.minimaltv.launcher.data.media.NowPlayingMonitor
import com.minimaltv.launcher.data.media.NowPlayingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Superposición interactiva de música en la esquina inferior derecha con prioridad del
 * control remoto (D-Pad):
 *  - Solo 3 botones vectoriales blancos limpios (Anterior · Pausar/Reproducir · Siguiente),
 *    sin resaltado permanente cuando no están seleccionados y sin botón X.
 *  - Al pausar la canción, desactiva el segundo plano (oculta la barra/superposición).
 *  - Al volver a presionar el botón "T", reabre la superposición mostrando la canción aún en pausa.
 */
class MusicControlOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var monitor: NowPlayingMonitor? = null
    private var rootView: View? = null

    private var artView: ImageView? = null
    private var appLabelView: TextView? = null
    private var titleView: TextView? = null
    private var artistView: TextView? = null
    private var playPauseIcon: ImageView? = null
    private var playPauseContainer: FrameLayout? = null
    private var lastState: NowPlayingState = NowPlayingState()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        // Reutiliza el monitor compartido ya conectado y con caché en memoria (0 ms de parpadeo)
        monitor = (application as FonseTvApplication).sharedNowPlayingMonitor
        lastState = monitor?.state?.value ?: NowPlayingState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()

        when (intent?.action) {
            ACTION_HIDE -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> {
                if (isVisible) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (rootView == null) {
            attachInteractiveOverlay()
            observeNowPlaying()
            monitor?.refresh()
        } else {
            monitor?.refresh()
            playPauseContainer?.requestFocus()
        }

        isVisible = true
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Control flotante de música Fonse TV",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)

        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Fonse TV · Control de música")
            .setSmallIcon(R.drawable.ic_music_note_clean)
            .setOngoing(true)
            .build()

        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    override fun onDestroy() {
        isVisible = false
        mainHandler.removeCallbacksAndMessages(null)
        scope.cancel()
        // No detenemos el monitor compartido para mantener la conexión y caché siempre calientes
        rootView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        rootView = null
        super.onDestroy()
    }

    private fun observeNowPlaying() {
        val mon = monitor ?: return
        scope.launch {
            mon.state.collectLatest { state ->
                lastState = state
                renderState(state)
            }
        }
    }

    private fun attachInteractiveOverlay() {
        val wrapper = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_BACK,
                        KeyEvent.KEYCODE_ESCAPE -> {
                            stopSelf()
                            return true
                        }
                        TCL_TKEY_KEYCODE -> {
                            toggleDebounced(this@MusicControlOverlayService)
                            return true
                        }
                    }
                }
                return super.dispatchKeyEvent(event)
            }
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padH = dp(16)
            val padV = dp(14)
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                // Fondo negro ligeramente transparente (~86 % opacidad) + borde rojo fino
                setColor(Color.argb(220, 9, 9, 12))
                setStroke(dp(2), Color.parseColor("#E50914"))
            }
        }

        // Fila superior: Carátula + Título + Artista
        val infoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val art = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#1A1A20"))
            }
            setImageResource(R.drawable.ic_music_note_clean)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            clipToOutline = true
        }
        artView = art
        infoRow.addView(art, LinearLayout.LayoutParams(dp(52), dp(52)).apply {
            marginEnd = dp(12)
        })

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val appLabel = TextView(this).apply {
            text = "SPOTIFY"
            setTextColor(Color.parseColor("#E50914"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.08f
            maxLines = 1
        }
        appLabelView = appLabel
        textCol.addView(appLabel)

        val title = TextView(this).apply {
            text = "Sin reproducción activa"
            setTextColor(Color.parseColor("#F4F4F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleView = title
        textCol.addView(title, LinearLayout.LayoutParams(dp(228), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(2)
        })

        val artist = TextView(this).apply {
            text = "Abre Spotify para escuchar música"
            setTextColor(Color.parseColor("#A1A1AA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        artistView = artist
        textCol.addView(artist, LinearLayout.LayoutParams(dp(228), LinearLayout.LayoutParams.WRAP_CONTENT))

        infoRow.addView(textCol)
        card.addView(infoRow)

        // Fila inferior: exactamente 3 botones vectoriales uniformes (Anterior · Pausar/Reproducir · Siguiente)
        val controlsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val (prevBtn, _) = createVectorControlButton(R.drawable.ic_media_prev_clean) {
            monitor?.skipPrevious()
        }
        val (playBtn, playImg) = createVectorControlButton(R.drawable.ic_media_pause_clean) {
            val wasPlaying = lastState.isPlaying
            monitor?.togglePlayPause()
            // Al pausar la canción, se desactiva el modo segundo plano cerrando el panel flotante;
            // volver a pulsar T reabre el panel mostrando la canción aún en pausa.
            if (wasPlaying) {
                mainHandler.postDelayed({ stopSelf() }, 180L)
            }
        }
        playPauseContainer = playBtn
        playPauseIcon = playImg

        val (nextBtn, _) = createVectorControlButton(R.drawable.ic_media_next_clean) {
            monitor?.skipNext()
        }

        val btnWidth = dp(90)
        val btnHeight = dp(42)
        val gap = dp(10)

        controlsRow.addView(prevBtn, LinearLayout.LayoutParams(btnWidth, btnHeight).apply { marginEnd = gap })
        controlsRow.addView(playBtn, LinearLayout.LayoutParams(btnWidth, btnHeight).apply { marginEnd = gap })
        controlsRow.addView(nextBtn, LinearLayout.LayoutParams(btnWidth, btnHeight))

        card.addView(controlsRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })

        wrapper.addView(card)

        // Pintar el estado en caché ANTES de añadir la vista al WindowManager -> CERO parpadeo por defecto
        renderState(monitor?.state?.value ?: lastState)

        // Toma prioridad inmediata del control remoto (D-Pad)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = dp(28)
            y = dp(24)
        }

        rootView = wrapper
        runCatching {
            windowManager?.addView(wrapper, params)
            playBtn.post { playBtn.requestFocus() }
        }
    }

    /**
     * Todos los botones tienen exactamente el mismo estilo gris oscuro cuando NO están seleccionados,
     * y solo se resaltan en rojo cine (#E50914) con borde blanco al recibir el foco del control remoto.
     */
    private fun createVectorControlButton(
        iconRes: Int,
        onClick: () -> Unit
    ): Pair<FrameLayout, ImageView> {
        val idleBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor("#202026"))
            setStroke(dp(1), Color.parseColor("#3F3F46"))
        }
        val focusedBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor("#E50914"))
            setStroke(dp(2), Color.WHITE)
        }
        val selector = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focusedBg)
            addState(intArrayOf(android.R.attr.state_pressed), focusedBg)
            addState(intArrayOf(), idleBg)
        }

        val icon = ImageView(this).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        val box = FrameLayout(this).apply {
            background = selector
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            addView(icon, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            setOnClickListener { onClick() }
            setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN &&
                    (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
                ) {
                    onClick()
                    true
                } else {
                    false
                }
            }
        }
        return box to icon
    }

    private fun renderState(state: NowPlayingState) {
        if (!state.isVisible) {
            appLabelView?.text = "SPOTIFY · EN PAUSA"
            titleView?.text = "Sin reproducción activa"
            artistView?.text = "Pulsa ▶ para reanudar"
            playPauseIcon?.setImageResource(R.drawable.ic_media_play_clean)
            artView?.setPadding(dp(10), dp(10), dp(10), dp(10))
            artView?.setImageResource(R.drawable.ic_music_note_clean)
            return
        }

        val status = if (state.isPlaying) "REPRODUCIENDO" else "EN PAUSA"
        appLabelView?.text = "${state.appLabel.uppercase()} · $status"
        titleView?.text = state.title
        artistView?.text = state.artist.ifBlank { state.appLabel }
        playPauseIcon?.setImageResource(
            if (state.isPlaying) R.drawable.ic_media_pause_clean else R.drawable.ic_media_play_clean
        )

        if (state.albumArt != null) {
            artView?.setPadding(0, 0, 0, 0)
            artView?.setImageBitmap(state.albumArt)
        } else if (!state.albumArtUri.isNullOrBlank()) {
            val target = artView
            if (target != null) {
                target.setPadding(0, 0, 0, 0)
                val request = ImageRequest.Builder(this)
                    .data(state.albumArtUri)
                    .target(target)
                    .build()
                Coil.imageLoader(this).enqueue(request)
            }
        } else {
            artView?.setPadding(dp(10), dp(10), dp(10), dp(10))
            artView?.setImageResource(R.drawable.ic_music_note_clean)
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    companion object {
        private const val CHANNEL_ID = "fonse_tv_music_overlay"
        private const val NOTIFICATION_ID = 4103
        const val TCL_TKEY_KEYCODE = 4020
        const val ACTION_TOGGLE = "com.minimaltv.launcher.music.TOGGLE"
        const val ACTION_HIDE = "com.minimaltv.launcher.music.HIDE"

        @Volatile
        var isVisible: Boolean = false
            private set

        @Volatile
        private var lastToggleElapsedMs: Long = 0L

        fun toggleDebounced(context: Context) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastToggleElapsedMs < 800L) return
            lastToggleElapsedMs = now

            if (isVisible) {
                isVisible = false
                context.stopService(Intent(context, MusicControlOverlayService::class.java))
                return
            }

            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, MusicControlOverlayService::class.java).apply {
                action = ACTION_TOGGLE
            }
            context.startForegroundService(intent)
        }
    }
}
