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
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.minimaltv.launcher.MainActivity
import com.minimaltv.launcher.data.apps.StreamingAppCatalog
import com.minimaltv.launcher.data.media.SpotifyBackgroundGuard
import com.minimaltv.launcher.data.model.LauncherPrefs
import com.minimaltv.launcher.data.model.RemapAction
import com.minimaltv.launcher.data.model.RemappableButton
import com.minimaltv.launcher.data.prefs.LauncherPreferencesRepository
import com.minimaltv.launcher.data.system.SleepTimerManager
import com.minimaltv.launcher.ui.LauncherTab
import java.lang.ref.WeakReference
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
        activeInstance = WeakReference(this)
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

        // Botones remapeables configurados por el usuario (Rojo, Verde, Amarillo, Azul, INFO)
        val remappedBtn = RemappableButton.fromKeyCode(code)
        if (remappedBtn != null) {
            val mappedAction = currentPrefs.buttonRemaps[remappedBtn] ?: RemapAction.NONE
            if (mappedAction != RemapAction.NONE) {
                if (action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    executeRemappedAction(mappedAction)
                }
                return true
            }
        }

        return false
    }

    private fun executeRemappedAction(action: RemapAction) {
        val ctx = applicationContext
        when (action) {
            RemapAction.NONE -> Unit
            RemapAction.TOGGLE_NIGHT_MODE -> {
                if (!Settings.canDrawOverlays(ctx)) {
                    Toast.makeText(ctx, "Activa permiso de superposición en Fonse TV", Toast.LENGTH_SHORT).show()
                    return
                }
                val next = currentPrefs.nightModeLevel.next()
                NightModeOverlayService.apply(ctx, next)
                scope.launch(Dispatchers.IO) {
                    runCatching { prefsRepo.setNightModeLevel(next) }
                }
                Toast.makeText(ctx, "Modo Noche: ${next.labelEs}", Toast.LENGTH_SHORT).show()
            }
            RemapAction.CYCLE_SLEEP_TIMER -> {
                val mins = SleepTimerManager.cyclePreset(ctx)
                val msg = if (mins > 0) "Apagado automático: $mins min" else "Temporizador desactivado"
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
            }
            RemapAction.OPEN_SEARCH -> {
                val intent = Intent(ctx, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_OPEN_TAB, LauncherTab.SEARCH.name)
                }
                runCatching { ctx.startActivity(intent) }
            }
            RemapAction.OPEN_HOME -> {
                val intent = Intent(ctx, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(MainActivity.EXTRA_OPEN_TAB, LauncherTab.HOME.name)
                }
                runCatching { ctx.startActivity(intent) }
            }
            RemapAction.OPEN_BROWSER -> {
                StreamingAppCatalog.launchApp(ctx, "com.phlox.tvwebbrowser")
            }
            RemapAction.OPEN_SPOTIFY -> {
                StreamingAppCatalog.launchApp(ctx, SpotifyBackgroundGuard.SPOTIFY_PACKAGE)
            }
            RemapAction.OPEN_YOUTUBE -> {
                if (!StreamingAppCatalog.launchApp(ctx, "com.liskovsoft.smarttubetv.beta")) {
                    StreamingAppCatalog.launchApp(ctx, "com.google.android.youtube.tv")
                }
            }
        }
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
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        if (tKeyReceiverRegistered) {
            runCatching { applicationContext.unregisterReceiver(dynamicTKeyReceiver) }
            tKeyReceiverRegistered = false
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var activeInstance: WeakReference<RemoteShortcutAccessibilityService>? = null

        fun requestSleepNow(): Boolean {
            val svc = activeInstance?.get() ?: return false
            return runCatching {
                svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            }.getOrDefault(false)
        }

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
