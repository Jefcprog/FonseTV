package com.minimaltv.launcher.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.minimaltv.launcher.BuildConfig
import com.minimaltv.launcher.data.model.LauncherPrefs
import com.minimaltv.launcher.data.model.NightModeLevel
import com.minimaltv.launcher.data.model.OverlayCorner
import com.minimaltv.launcher.data.model.TmdbConnectionMode
import com.minimaltv.launcher.data.tmdb.TmdbEndpointValidator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.launcherDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "minimal_tv_prefs"
)

class LauncherPreferencesRepository(private val context: Context) {

    private object Keys {
        val TMDB_MODE = stringPreferencesKey("tmdb_mode")
        val TMDB_API_KEY = stringPreferencesKey("tmdb_api_key")
        val TMDB_PROXY_URL = stringPreferencesKey("tmdb_proxy_url")
        val REGION = stringPreferencesKey("region")
        val LANGUAGE = stringPreferencesKey("language")
        val PINNED_PACKAGES = stringPreferencesKey("pinned_packages_csv")
        val HIDDEN_PACKAGES = stringSetPreferencesKey("hidden_packages")
        val UNHIDDEN_PACKAGES = stringSetPreferencesKey("unhidden_packages")
        val DISMISSED_WATCH_NEXT = stringSetPreferencesKey("dismissed_watch_next_keys")
        val SHOW_NATIVE_ROWS = booleanPreferencesKey("show_native_rows")
        val SHOW_TMDB_ROWS = booleanPreferencesKey("show_tmdb_rows")
        val NIGHT_MODE_LEVEL = stringPreferencesKey("night_mode_level")
        val OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        val OVERLAY_CORNER = stringPreferencesKey("overlay_corner")
    }

    val prefsFlow: Flow<LauncherPrefs> = context.launcherDataStore.data.map { prefs ->
        mapPreferencesToLauncherPrefs(prefs)
    }

    companion object {
        internal fun mapPreferencesToLauncherPrefs(
            prefs: Preferences,
            defaultTmdbApiKey: String = BuildConfig.DEFAULT_TMDB_API_KEY,
            defaultTmdbProxyUrl: String = BuildConfig.DEFAULT_TMDB_PROXY_URL
        ): LauncherPrefs {
            val savedKey = prefs[Keys.TMDB_API_KEY].orEmpty().trim()
            val effectiveKey = if (savedKey.isNotBlank()) savedKey else defaultTmdbApiKey
            val savedProxy = prefs[Keys.TMDB_PROXY_URL].orEmpty().trim()
            val effectiveProxy = if (savedProxy.isNotBlank()) savedProxy else defaultTmdbProxyUrl
            val savedModeRaw = prefs[Keys.TMDB_MODE]
            val effectiveMode = TmdbEndpointValidator.resolveInitialMode(savedModeRaw, effectiveProxy)
            val pinnedRaw = prefs[Keys.PINNED_PACKAGES].orEmpty()
            val pinnedList = pinnedRaw
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            val corner = runCatching {
                OverlayCorner.valueOf(prefs[Keys.OVERLAY_CORNER] ?: OverlayCorner.TOP_END.name)
            }.getOrDefault(OverlayCorner.TOP_END)

            val nightMode = runCatching {
                NightModeLevel.valueOf(prefs[Keys.NIGHT_MODE_LEVEL] ?: NightModeLevel.OFF.name)
            }.getOrDefault(NightModeLevel.OFF)

            return LauncherPrefs(
                tmdbMode = effectiveMode,
                tmdbApiKey = effectiveKey,
                tmdbProxyUrl = effectiveProxy,
                hasCustomTmdbKey = savedKey.isNotBlank(),
                region = prefs[Keys.REGION] ?: "EC",
                language = prefs[Keys.LANGUAGE] ?: "es-MX",
                pinnedPackages = pinnedList,
                hiddenPackages = prefs[Keys.HIDDEN_PACKAGES] ?: emptySet(),
                unhiddenPackages = prefs[Keys.UNHIDDEN_PACKAGES] ?: emptySet(),
                dismissedWatchNextKeys = prefs[Keys.DISMISSED_WATCH_NEXT] ?: emptySet(),
                showNativeRows = prefs[Keys.SHOW_NATIVE_ROWS] ?: true,
                showTmdbRows = prefs[Keys.SHOW_TMDB_ROWS] ?: true,
                nightModeLevel = nightMode,
                overlayEnabled = prefs[Keys.OVERLAY_ENABLED] ?: false,
                overlayCorner = corner
            )
        }
    }

    suspend fun updateTmdbMode(mode: TmdbConnectionMode) {
        context.launcherDataStore.edit { it[Keys.TMDB_MODE] = mode.name }
    }

    suspend fun updateTmdbApiKey(apiKey: String) {
        context.launcherDataStore.edit { it[Keys.TMDB_API_KEY] = apiKey.trim() }
    }

    suspend fun updateTmdbProxyUrl(proxyUrl: String) {
        context.launcherDataStore.edit { it[Keys.TMDB_PROXY_URL] = proxyUrl.trim().trimEnd('/') }
    }

    suspend fun clearCustomTmdbCredentials() {
        context.launcherDataStore.edit {
            it.remove(Keys.TMDB_MODE)
            it.remove(Keys.TMDB_API_KEY)
            it.remove(Keys.TMDB_PROXY_URL)
        }
    }

    suspend fun updateRegion(region: String) {
        context.launcherDataStore.edit { it[Keys.REGION] = region.trim().uppercase() }
    }

    suspend fun updateLanguage(language: String) {
        context.launcherDataStore.edit { it[Keys.LANGUAGE] = language.trim() }
    }

    suspend fun setShowNativeRows(enabled: Boolean) {
        context.launcherDataStore.edit { it[Keys.SHOW_NATIVE_ROWS] = enabled }
    }

    suspend fun setShowTmdbRows(enabled: Boolean) {
        context.launcherDataStore.edit { it[Keys.SHOW_TMDB_ROWS] = enabled }
    }

    suspend fun setNightModeLevel(level: NightModeLevel) {
        context.launcherDataStore.edit { it[Keys.NIGHT_MODE_LEVEL] = level.name }
    }

    suspend fun setOverlayEnabled(enabled: Boolean) {
        context.launcherDataStore.edit { it[Keys.OVERLAY_ENABLED] = enabled }
    }

    suspend fun setOverlayCorner(corner: OverlayCorner) {
        context.launcherDataStore.edit { it[Keys.OVERLAY_CORNER] = corner.name }
    }

    suspend fun moveApp(packageName: String, delta: Int, currentOrder: List<String>) {
        context.launcherDataStore.edit { prefs ->
            val saved = prefs[Keys.PINNED_PACKAGES]
                .orEmpty()
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            // Fusionar orden guardado con las apps actuales para preservar cualquier orden previo
            val merged = LinkedHashSet<String>()
            saved.filter { it in currentOrder }.forEach { merged.add(it) }
            currentOrder.forEach { merged.add(it) }

            val list = merged.toMutableList()
            val index = list.indexOf(packageName)
            if (index >= 0) {
                val target = (index + delta).coerceIn(0, list.lastIndex)
                if (target != index) {
                    val item = list.removeAt(index)
                    list.add(target, item)
                    prefs[Keys.PINNED_PACKAGES] = list.joinToString(",")
                }
            }
        }
    }

    suspend fun moveAppToFront(packageName: String, currentOrder: List<String>) {
        context.launcherDataStore.edit { prefs ->
            val saved = prefs[Keys.PINNED_PACKAGES]
                .orEmpty()
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            val merged = LinkedHashSet<String>()
            merged.add(packageName)
            saved.filter { it in currentOrder }.forEach { merged.add(it) }
            currentOrder.forEach { merged.add(it) }

            prefs[Keys.PINNED_PACKAGES] = merged.joinToString(",")
        }
    }

    suspend fun setAppHidden(packageName: String, hide: Boolean) {
        context.launcherDataStore.edit { prefs ->
            val hidden = (prefs[Keys.HIDDEN_PACKAGES] ?: emptySet()).toMutableSet()
            val unhidden = (prefs[Keys.UNHIDDEN_PACKAGES] ?: emptySet()).toMutableSet()
            if (hide) {
                hidden.add(packageName)
                unhidden.remove(packageName)
            } else {
                hidden.remove(packageName)
                unhidden.add(packageName)
            }
            prefs[Keys.HIDDEN_PACKAGES] = hidden
            prefs[Keys.UNHIDDEN_PACKAGES] = unhidden
        }
    }

    suspend fun dismissWatchNextKey(episodeKey: String) {
        val clean = episodeKey.trim()
        if (clean.isEmpty()) return
        context.launcherDataStore.edit { prefs ->
            val current = (prefs[Keys.DISMISSED_WATCH_NEXT] ?: emptySet()).toMutableSet()
            current.add(clean)
            prefs[Keys.DISMISSED_WATCH_NEXT] = current
        }
    }
}
