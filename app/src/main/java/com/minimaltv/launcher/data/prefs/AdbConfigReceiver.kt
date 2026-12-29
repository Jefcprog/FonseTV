package com.minimaltv.launcher.data.prefs

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.minimaltv.launcher.data.model.TmdbConnectionMode
import com.minimaltv.launcher.data.tmdb.ProxyValidationResult
import com.minimaltv.launcher.data.tmdb.TmdbEndpointValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Permite configurar Fonse TV desde la PC usando ADB en builds debug sin escribir con el mando
 * (en builds release este receiver tiene android:exported="false" por seguridad):
 * adb shell am broadcast -a com.minimaltv.launcher.ACTION_CONFIGURE \
 *     --es tmdb_api_key "TU_CLAVE" --es region "EC" --es language "es-MX"
 */
class AdbConfigReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CONFIGURE) return

        val pendingResult = goAsync()
        val apiKey = intent.getStringExtra(EXTRA_TMDB_API_KEY)
        val proxyUrl = intent.getStringExtra(EXTRA_TMDB_PROXY_URL)
        val region = intent.getStringExtra(EXTRA_REGION)
        val language = intent.getStringExtra(EXTRA_LANGUAGE)

        val repo = LauncherPreferencesRepository(context.applicationContext)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (!proxyUrl.isNullOrBlank()) {
                    val check = TmdbEndpointValidator.validateProxyUrl(proxyUrl)
                    if (check is ProxyValidationResult.Valid) {
                        repo.updateTmdbProxyUrl(check.normalizedUrl)
                        repo.updateTmdbMode(TmdbConnectionMode.PROXY)
                    }
                } else if (!apiKey.isNullOrBlank()) {
                    repo.updateTmdbApiKey(apiKey)
                    repo.updateTmdbMode(TmdbConnectionMode.DIRECT)
                }
                if (!region.isNullOrBlank()) repo.updateRegion(region)
                if (!language.isNullOrBlank()) repo.updateLanguage(language)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_CONFIGURE = "com.minimaltv.launcher.ACTION_CONFIGURE"
        const val EXTRA_TMDB_API_KEY = "tmdb_api_key"
        const val EXTRA_TMDB_PROXY_URL = "tmdb_proxy_url"
        const val EXTRA_REGION = "region"
        const val EXTRA_LANGUAGE = "language"
    }
}
