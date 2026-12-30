package com.minimaltv.launcher.data.model

import android.graphics.drawable.Drawable

data class AppItem(
    val packageName: String,
    val label: String,
    val banner: Drawable?,
    val icon: Drawable?,
    val isPinned: Boolean,
    val isHidden: Boolean,
    val isSystemApp: Boolean,
    val isStreamingApp: Boolean,
    val tmdbProviderIds: List<Int>
)

data class TvInputItem(
    val id: String,
    val label: String,
    val isHdmi: Boolean,
    val isConnected: Boolean
)

data class NativeRecommendation(
    val id: Long,
    val title: String,
    val subtitle: String?,
    val packageName: String,
    val appName: String,
    val posterUrl: String?,
    val intentUri: String?,
    val durationMs: Long,
    val playbackPositionMs: Long,
    val episodeDismissKey: String? = null
) {
    val progressFraction: Float
        get() = if (durationMs > 0L && playbackPositionMs > 0L) {
            (playbackPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

data class NativeChannelRow(
    val channelId: Long,
    val channelName: String,
    val packageName: String,
    val appName: String,
    val items: List<NativeRecommendation>
)

enum class MediaType(val apiPath: String, val labelEs: String) {
    MOVIE("movie", "Película"),
    TV("tv", "Serie")
}

data class MatchedProvider(
    val providerId: Int,
    val providerName: String,
    val packageName: String
)

data class TmdbRecommendation(
    val id: Int,
    val title: String,
    val overview: String,
    val mediaType: MediaType,
    val posterUrl: String?,
    val backdropUrl: String?,
    val releaseYear: String,
    val voteAverage: Double,
    val availableInstalledApps: List<MatchedProvider>
)

data class AppRecommendationRow(
    val packageName: String,
    val appName: String,
    val items: List<TmdbRecommendation>
)

enum class OverlayCorner(val labelEs: String) {
    TOP_END("Arriba derecha"),
    TOP_START("Arriba izquierda"),
    BOTTOM_END("Abajo derecha"),
    BOTTOM_START("Abajo izquierda")
}

enum class NightModeLevel(val labelEs: String, val overlayAlpha: Int) {
    OFF("Desactivado", 0),
    SOFT("Suave", 48),
    MEDIUM("Medio", 92),
    STRONG("Intenso", 136);

    fun next(): NightModeLevel = when (this) {
        OFF -> SOFT
        SOFT -> MEDIUM
        MEDIUM -> STRONG
        STRONG -> OFF
    }
}

enum class TmdbConnectionMode(val labelEs: String) {
    DIRECT("Directo (TMDB)"),
    PROXY("Proxy propio")
}

data class LauncherPrefs(
    val tmdbMode: TmdbConnectionMode = TmdbConnectionMode.DIRECT,
    val tmdbApiKey: String = "",
    val tmdbProxyUrl: String = "",
    val hasCustomTmdbKey: Boolean = false,
    val region: String = "EC",
    val language: String = "es-MX",
    val pinnedPackages: List<String> = emptyList(),
    val hiddenPackages: Set<String> = emptySet(),
    val unhiddenPackages: Set<String> = emptySet(),
    val dismissedWatchNextKeys: Set<String> = emptySet(),
    val showNativeRows: Boolean = true,
    val showTmdbRows: Boolean = true,
    val reducedMotion: Boolean = false,
    val nightModeLevel: NightModeLevel = NightModeLevel.OFF,
    val overlayEnabled: Boolean = false,
    val overlayCorner: OverlayCorner = OverlayCorner.TOP_END
) {
    val hasTmdbSource: Boolean
        get() = when (tmdbMode) {
            TmdbConnectionMode.PROXY -> tmdbProxyUrl.isNotBlank()
            TmdbConnectionMode.DIRECT -> tmdbApiKey.isNotBlank()
        }
}
