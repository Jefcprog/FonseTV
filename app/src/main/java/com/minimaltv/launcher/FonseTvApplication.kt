package com.minimaltv.launcher

import android.app.Application
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.minimaltv.launcher.data.media.NowPlayingMonitor
import com.minimaltv.launcher.data.system.LiveNetworkMonitor
import com.minimaltv.launcher.overlay.MusicControlOverlayService
import com.minimaltv.launcher.overlay.TclTKeyReceiver

/**
 * Configura Coil con consumo estricto de RAM (máx. 16 MB en memoria + RGB_565),
 * mantiene una única instancia caliente de NowPlayingMonitor (cero parpadeo al pulsar T),
 * inicia el monitor continuo de red (/proc/net/dev) desde el arranque y libera caché
 * automáticamente al abrir otra app de streaming o HDMI.
 */
class FonseTvApplication : Application(), ImageLoaderFactory {

    private var cachedLoader: ImageLoader? = null

    lateinit var sharedNowPlayingMonitor: NowPlayingMonitor
        private set

    private val appTKeyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == TclTKeyReceiver.ACTION_TCL_TKEY) {
                MusicControlOverlayService.toggleDebounced(applicationContext)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        LiveNetworkMonitor.start()
        sharedNowPlayingMonitor = NowPlayingMonitor(this).also { it.start() }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                appTKeyReceiver,
                IntentFilter(TclTKeyReceiver.ACTION_TCL_TKEY),
                ContextCompat.RECEIVER_EXPORTED
            )
        }
    }

    override fun newImageLoader(): ImageLoader {
        val loader = ImageLoader.Builder(this)
            .allowRgb565(true)
            .crossfade(false)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(16 * 1024 * 1024)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_posters"))
                    .maxSizeBytes(32L * 1024L * 1024L)
                    .build()
            }
            .build()
        cachedLoader = loader
        return loader
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            cachedLoader?.memoryCache?.clear()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        cachedLoader?.memoryCache?.clear()
    }
}
