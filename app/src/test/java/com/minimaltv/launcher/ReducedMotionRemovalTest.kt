package com.minimaltv.launcher

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.minimaltv.launcher.data.model.LauncherPrefs
import com.minimaltv.launcher.data.model.NightModeLevel
import com.minimaltv.launcher.data.model.OverlayCorner
import com.minimaltv.launcher.data.model.TmdbConnectionMode
import com.minimaltv.launcher.data.prefs.LauncherPreferencesRepository
import com.minimaltv.launcher.ui.LauncherUiState
import com.minimaltv.launcher.ui.LauncherViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReducedMotionRemovalTest {

    @Test
    fun legacyReducedMotionKeyInDataStoreIsIgnoredAndPreservesAllOtherPreferences() {
        val legacyPrefs = mutablePreferencesOf(
            booleanPreferencesKey("reduced_motion") to true,
            stringPreferencesKey("tmdb_mode") to TmdbConnectionMode.PROXY.name,
            stringPreferencesKey("tmdb_proxy_url") to "http://192.168.100.90/1",
            stringPreferencesKey("region") to "EC",
            stringPreferencesKey("language") to "es-MX",
            stringPreferencesKey("pinned_packages_csv") to "com.crunchyroll.crunchyroid,com.disney.disneyplus",
            stringSetPreferencesKey("hidden_packages") to setOf("com.example.hidden"),
            stringSetPreferencesKey("unhidden_packages") to setOf("com.example.shown"),
            stringSetPreferencesKey("dismissed_watch_next_keys") to setOf("ep|pkg|show|s=1|e=1|t="),
            booleanPreferencesKey("show_native_rows") to false,
            booleanPreferencesKey("show_tmdb_rows") to true,
            stringPreferencesKey("night_mode_level") to NightModeLevel.MEDIUM.name,
            booleanPreferencesKey("overlay_enabled") to true,
            stringPreferencesKey("overlay_corner") to OverlayCorner.BOTTOM_END.name
        )

        val mapped = LauncherPreferencesRepository.mapPreferencesToLauncherPrefs(
            prefs = legacyPrefs,
            defaultTmdbApiKey = "",
            defaultTmdbProxyUrl = ""
        )

        assertEquals(TmdbConnectionMode.PROXY, mapped.tmdbMode)
        assertEquals("http://192.168.100.90/1", mapped.tmdbProxyUrl)
        assertEquals("EC", mapped.region)
        assertEquals("es-MX", mapped.language)
        assertEquals(listOf("com.crunchyroll.crunchyroid", "com.disney.disneyplus"), mapped.pinnedPackages)
        assertEquals(setOf("com.example.hidden"), mapped.hiddenPackages)
        assertEquals(setOf("com.example.shown"), mapped.unhiddenPackages)
        assertEquals(setOf("ep|pkg|show|s=1|e=1|t="), mapped.dismissedWatchNextKeys)
        assertFalse(mapped.showNativeRows)
        assertTrue(mapped.showTmdbRows)
        assertEquals(NightModeLevel.MEDIUM, mapped.nightModeLevel)
        assertTrue(mapped.overlayEnabled)
        assertEquals(OverlayCorner.BOTTOM_END, mapped.overlayCorner)
    }

    @Test
    fun settingsScreenAndStateNoLongerExposeReducedMotionToggleApi() {
        // LauncherPrefs no conserva el campo reducedMotion
        assertFalse(LauncherPrefs::class.java.declaredFields.any { it.name == "reducedMotion" })

        // ViewModel y Repository no exponen setReducedMotion
        assertFalse(LauncherViewModel::class.java.declaredMethods.any { it.name == "setReducedMotion" })
        assertFalse(LauncherPreferencesRepository::class.java.declaredMethods.any { it.name == "setReducedMotion" })

        // SettingsScreen ya no recibe onToggleReducedMotion (11 parámetros declarados: state + 10 callbacks, más Composer + changed + changed1 de Compose)
        val settingsClass = Class.forName("com.minimaltv.launcher.ui.screens.SettingsAndDialogsKt")
        val settingsScreenMethod = settingsClass.declaredMethods.single { it.name == "SettingsScreen" }
        val nonSyntheticParamTypes = settingsScreenMethod.parameterTypes.takeWhile {
            it.name != "androidx.compose.runtime.Composer"
        }
        assertEquals(LauncherUiState::class.java, nonSyntheticParamTypes.first())
        assertEquals(
            "SettingsScreen debe aceptar exactamente 11 parámetros (sin onToggleReducedMotion)",
            11,
            nonSyntheticParamTypes.size
        )
    }
}
