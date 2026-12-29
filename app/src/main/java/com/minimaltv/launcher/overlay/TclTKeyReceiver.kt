package com.minimaltv.launcher.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.minimaltv.launcher.data.prefs.LauncherPreferencesRepository
import com.minimaltv.launcher.data.system.LiveNetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 1) Escucha el broadcast nativo del botón "T en un círculo" del control TCL
 *    (`tcl.sys.intent.action.TKey`) para abrir/cerrar la superposición interactiva de música.
 * 2) Al encender el televisor (`BOOT_COMPLETED`), inicia el monitor continuo de red y
 *    restaura la superposición de RAM/Almacenamiento/Red si estaba activada.
 */
class TclTKeyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        when (action) {
            ACTION_TCL_TKEY -> {
                MusicControlOverlayService.toggleDebounced(context.applicationContext)
            }
            Intent.ACTION_BOOT_COMPLETED -> {
                val appCtx = context.applicationContext
                LiveNetworkMonitor.start()
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val prefs = LauncherPreferencesRepository(appCtx).prefsFlow.first()
                        if (prefs.overlayEnabled && Settings.canDrawOverlays(appCtx)) {
                            SystemStatsOverlayService.start(appCtx, prefs.overlayCorner)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_TCL_TKEY = "tcl.sys.intent.action.TKey"
    }
}
