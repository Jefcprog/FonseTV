package com.minimaltv.launcher.data.apps

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.minimaltv.launcher.data.media.SpotifyBackgroundGuard

data class StreamingPlatformSpec(
    val displayName: String,
    val packageNames: Set<String>,
    val tmdbProviderIds: List<Int>,
    val searchUriTemplate: String? = null
)

/**
 * Catálogo de plataformas de streaming para Android TV / Google TV y su correspondencia
 * con los IDs oficiales de proveedores de suscripción ("flatrate") en TMDB.
 */
object StreamingAppCatalog {

    val platforms: List<StreamingPlatformSpec> = listOf(
        StreamingPlatformSpec(
            displayName = "Netflix",
            packageNames = setOf("com.netflix.ninja", "com.netflix.mediaclient"),
            tmdbProviderIds = listOf(8),
            searchUriTemplate = "https://www.netflix.com/search?q={query}"
        ),
        StreamingPlatformSpec(
            displayName = "Prime Video",
            packageNames = setOf(
                "com.amazon.amazonvideo.livingroom",
                "com.amazon.avod.thirdpartyclient"
            ),
            tmdbProviderIds = listOf(119, 9),
            searchUriTemplate = "https://app.primevideo.com/search?phrase={query}"
        ),
        StreamingPlatformSpec(
            displayName = "Disney+",
            packageNames = setOf("com.disney.disneyplus"),
            tmdbProviderIds = listOf(337),
            searchUriTemplate = "https://www.disneyplus.com/search?q={query}"
        ),
        StreamingPlatformSpec(
            displayName = "Max",
            packageNames = setOf("com.wbd.stream", "com.hbo.hbonow", "com.hbo.android.app"),
            tmdbProviderIds = listOf(1899, 384),
            searchUriTemplate = "https://play.max.com/search?q={query}"
        ),
        StreamingPlatformSpec(
            displayName = "Apple TV+",
            packageNames = setOf("com.apple.atve.androidtv.appletv", "com.apple.atve.sony.appletv"),
            tmdbProviderIds = listOf(350),
            searchUriTemplate = "https://tv.apple.com/search?term={query}"
        ),
        StreamingPlatformSpec(
            displayName = "Crunchyroll",
            packageNames = setOf("com.crunchyroll.crunchyroid"),
            tmdbProviderIds = listOf(283),
            searchUriTemplate = "https://www.crunchyroll.com/search?q={query}"
        ),
        StreamingPlatformSpec(
            displayName = "Paramount+",
            packageNames = setOf("com.cbs.ott", "com.cbs.ca"),
            tmdbProviderIds = listOf(531)
        ),
        StreamingPlatformSpec(
            displayName = "SkyShowtime",
            packageNames = setOf("com.skyshowtime.skyshowtime.google"),
            tmdbProviderIds = listOf(1773)
        ),
        StreamingPlatformSpec(
            displayName = "Movistar Plus+",
            packageNames = setOf("es.plus.yomvi", "com.movistarplus.androidtv"),
            tmdbProviderIds = listOf(149)
        ),
        StreamingPlatformSpec(
            displayName = "Filmin",
            packageNames = setOf("es.filmin.androidtv", "es.filmin"),
            tmdbProviderIds = listOf(63)
        ),
        StreamingPlatformSpec(
            displayName = "ViX",
            packageNames = setOf("com.univision.prendetv", "com.televisa.vix"),
            tmdbProviderIds = listOf(457)
        ),
        StreamingPlatformSpec(
            displayName = "MUBI",
            packageNames = setOf("com.mubi"),
            tmdbProviderIds = listOf(11)
        ),
        StreamingPlatformSpec(
            displayName = "Atresplayer",
            packageNames = setOf("com.a3.sgt", "com.atresplayer.androidtv"),
            tmdbProviderIds = listOf(62)
        ),
        StreamingPlatformSpec(
            displayName = "RTVE Play",
            packageNames = setOf("com.rtve.actualidad", "es.rtve.playtv"),
            tmdbProviderIds = listOf(541)
        ),
        StreamingPlatformSpec(
            displayName = "Plex",
            packageNames = setOf("com.plexapp.android"),
            tmdbProviderIds = listOf(538),
            searchUriTemplate = "https://watch.plex.tv/search?q={query}"
        ),
        // Plataformas multimedia locales / gratuitas (canales nativos de Android TV)
        StreamingPlatformSpec(
            displayName = "YouTube",
            packageNames = setOf(
                "com.google.android.youtube.tv",
                "com.liskovsoft.smarttubetv.beta",
                "com.teamsmart.videomanager.tv"
            ),
            tmdbProviderIds = emptyList(),
            searchUriTemplate = "https://www.youtube.com/results?search_query={query}"
        ),
        StreamingPlatformSpec(
            displayName = "Jellyfin",
            packageNames = setOf("org.jellyfin.androidtv"),
            tmdbProviderIds = emptyList()
        ),
        StreamingPlatformSpec(
            displayName = "Stremio",
            packageNames = setOf("com.stremio.one"),
            tmdbProviderIds = emptyList(),
            searchUriTemplate = "stremio:///search?search={query}"
        ),
        StreamingPlatformSpec(
            displayName = "Kodi",
            packageNames = setOf("org.xbmc.kodi"),
            tmdbProviderIds = emptyList()
        ),
        StreamingPlatformSpec(
            displayName = "Twitch",
            packageNames = setOf("tv.twitch.android.app"),
            tmdbProviderIds = emptyList()
        ),
        StreamingPlatformSpec(
            displayName = "Mercado Play",
            packageNames = setOf("com.mercadolibre.play"),
            tmdbProviderIds = emptyList()
        ),
        StreamingPlatformSpec(
            displayName = "DGO",
            packageNames = setOf("com.directv.dtvlatam"),
            tmdbProviderIds = emptyList()
        ),
        StreamingPlatformSpec(
            displayName = "Spotify",
            packageNames = setOf("com.spotify.tv.android"),
            tmdbProviderIds = emptyList()
        )
    )

    /**
     * Paquetes bloqueados para recomendaciones (Google TV Shop / PPV / anuncios / bloat TCL).
     * Nunca se mostrarán contenidos ni canales provenientes de estos paquetes.
     */
    val blockedRecommendationPackages: Set<String> = setOf(
        "com.google.android.videos",
        "com.google.android.apps.tv.launcherx",
        "com.google.android.tvrecommendations",
        "com.google.android.tvlauncher",
        "com.android.vending",
        "com.tcl.tvplus",
        "com.tcl.channel",
        "com.tcl.browser",
        "com.tcl.appcenter",
        "com.tcl.partnercustomizer"
    )

    fun findByPackage(packageName: String): StreamingPlatformSpec? {
        return platforms.firstOrNull { packageName in it.packageNames }
    }

    fun findByProviderId(providerId: Int): StreamingPlatformSpec? {
        return platforms.firstOrNull { providerId in it.tmdbProviderIds }
    }

    /**
     * Abre una app instalada. Si tiene un título seleccionado, intenta abrir búsqueda/deep-link
     * cuando la app lo soporta, y si falla abre directamente la app en primer plano.
     */
    fun launchApp(context: Context, packageName: String, titleHint: String? = null): Boolean {
        SpotifyBackgroundGuard.markUserLaunched(packageName)
        val pm = context.packageManager

        if (!titleHint.isNullOrBlank()) {
            val spec = findByPackage(packageName)
            val template = spec?.searchUriTemplate
            if (template != null) {
                val uri = Uri.parse(template.replace("{query}", Uri.encode(titleHint)))
                val deepIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage(packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (deepIntent.resolveActivity(pm) != null) {
                    runCatching {
                        context.startActivity(deepIntent)
                        return true
                    }
                }
            }
        }

        val leanbackIntent = pm.getLeanbackLaunchIntentForPackage(packageName)
        val launchIntent = leanbackIntent ?: pm.getLaunchIntentForPackage(packageName) ?: return false
        // Flags estándar de launcher: trae al frente la tarea existente sin recargarla desde cero
        launchIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        return runCatching {
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    /**
     * Abre el tráiler oficial en español directamente en YouTube / SmartTube instalado.
     */
    fun openTrailerInYouTube(context: Context, title: String): Boolean {
        val ytPackages = listOf(
            "com.liskovsoft.smarttubetv.beta",
            "com.teamsmart.videomanager.tv",
            "com.google.android.youtube.tv"
        )
        val query = "$title trailer español"
        val pm = context.packageManager
        for (pkg in ytPackages) {
            if (runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess) {
                return launchApp(context, pkg, query)
            }
        }
        val fallbackUri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, fallbackUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}
