package com.minimaltv.launcher.overlay

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.minimaltv.launcher.data.media.SpotifyBackgroundGuard
import com.minimaltv.launcher.data.model.LauncherPrefs
import com.minimaltv.launcher.data.model.OverlayShortcut
import com.minimaltv.launcher.data.prefs.LauncherPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Servicio de accesibilidad mínimo (NO lee contenido de pantalla) que escucha únicamente
 * el botón elegido del control remoto para mostrar u ocultar la superposición de RAM,
 * almacenamiento y red (Mbps) desde CUALQUIER aplicación (Netflix, Disney+, YouTube, etc.).
 */
class RemoteShortcutAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var prefsRepo: LauncherPreferencesRepository

    @Volatile
    private var currentPrefs: LauncherPrefs = LauncherPrefs()

    private var consumedLongPressKeyCode: Int = -1
    private var tKeyReceiverRegistered: Boolean = false
    private var lastForegroundPackage: String = ""

    private val dynamicTKeyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == TclTKeyReceiver.ACTION_TCL_TKEY) {
                MusicControlOverlayService.toggleDebounced(applicationContext)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefsRepo = LauncherPreferencesRepository(applicationContext)
        if (!tKeyReceiverRegistered) {
            runCatching {
                ContextCompat.registerReceiver(
                    applicationContext,
                    dynamicTKeyReceiver,
                    IntentFilter(TclTKeyReceiver.ACTION_TCL_TKEY),
                    ContextCompat.RECEIVER_EXPORTED
                )
                tKeyReceiverRegistered = true
            }
        }
        scope.launch {
            prefsRepo.prefsFlow.collectLatest { prefs ->
                currentPrefs = prefs
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isBlank() || pkg == "com.android.systemui") return

        // Si Spotify YA estaba reproduciendo en segundo plano (y NO fue un Cast desde el teléfono
        // vía mediashell ni un clic del usuario) e intenta saltar solo al frente al terminar canción,
        // lo devolvemos a segundo plano sin afectar nunca sesiones de Google Cast.
        if (pkg == SpotifyBackgroundGuard.SPOTIFY_PACKAGE &&
            lastForegroundPackage.isNotBlank() &&
            lastForegroundPackage != SpotifyBackgroundGuard.SPOTIFY_PACKAGE &&
            lastForegroundPackage != "com.google.android.apps.mediashell" &&
            !SpotifyBackgroundGuard.wasExplicitlyLaunchedRecently() &&
            SpotifyBackgroundGuard.isSpotifyPlayingInBackground
        ) {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am?.isMusicActive == true) {
                performGlobalAction(GLOBAL_ACTION_BACK)
                return
            }
        }

        if (pkg != packageName || event.className?.toString()?.contains("MainActivity") == true) {
            lastForegroundPackage = pkg
        }
    }

    override fun onInterrupt() = Unit

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val action = event.action

        // Botón "T en un círculo" del control TCL (keycode 4020): abre/cierra el control flotante de música
        if (code == MusicControlOverlayService.TCL_TKEY_KEYCODE) {
            if (action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                MusicControlOverlayService.toggleDebounced(applicationContext)
            }
            return true
        }

        // Exclusivamente el botón Menú (≡) muestra u oculta la superposición de RAM, almacenamiento y red
        if (code == KeyEvent.KEYCODE_MENU) {
            if (action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                toggleOverlayNow()
            }
            return true
        }

        return false
    }

    private fun toggleOverlayNow() {
        val ctx = applicationContext
        if (!Settings.canDrawOverlays(ctx)) return

        val nextEnabled = !SystemStatsOverlayService.isRunning
        if (nextEnabled) {
            SystemStatsOverlayService.start(ctx, currentPrefs.overlayCorner)
        } else {
            SystemStatsOverlayService.stop(ctx)
        }

        scope.launch(Dispatchers.IO) {
            runCatching { prefsRepo.setOverlayEnabled(nextEnabled) }
        }
    }

    override fun onDestroy() {
        if (tKeyReceiverRegistered) {
            runCatching { applicationContext.unregisterReceiver(dynamicTKeyReceiver) }
            tKeyReceiverRegistered = false
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, RemoteShortcutAccessibilityService::class.java)
                .flattenToString()
            val expectedShort = ComponentName(context, RemoteShortcutAccessibilityService::class.java)
                .flattenToShortString()
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabledServices.split(':').any {
                it.equals(expected, ignoreCase = true) || it.equals(expectedShort, ignoreCase = true)
            }
        }
    }
}
