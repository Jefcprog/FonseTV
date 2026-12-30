package com.minimaltv.launcher.data.tvprovider

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import androidx.core.content.ContextCompat
import androidx.tvprovider.media.tv.TvContractCompat
import com.minimaltv.launcher.data.apps.StreamingAppCatalog
import com.minimaltv.launcher.data.model.AppItem
import com.minimaltv.launcher.data.model.NativeRecommendation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lee únicamente los programas en progreso ("Seguir viendo" / WatchNext) de las apps instaladas:
 *  - Excluye explícitamente elementos de Watchlist (Mi Lista) y novedades promocionales.
 *  - Solo mantiene contenido que el usuario realmente está viendo (CONTINUE / NEXT).
 *  - Nunca muestra títulos o descripciones de episodios en inglés crudos del proveedor;
 *    genera subtítulos limpios en español de Latinoamérica ("Temporada X · Episodio Y" / "Continuar").
 *  - Filtro estricto anti-PPV y solo para apps instaladas y visibles.
 */
object WatchNextFilter {

    const val CONTINUE_HIDE_THRESHOLD_PERCENT = 95

    /**
     * Umbral heurístico inicial del 95 % para entradas CONTINUE con duración y posición válidas.
     * Si faltan datos válidos o el tipo no es CONTINUE, conserva la tarjeta.
     */
    fun shouldFilterNearCompleteContinue(
        watchNextType: Int?,
        durationMs: Long,
        positionMs: Long
    ): Boolean {
        if (watchNextType != TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE) {
            return false
        }
        if (durationMs <= 0L || positionMs < 0L) {
            return false
        }
        if (positionMs >= durationMs) return true
        return if (durationMs <= Long.MAX_VALUE / 100L) {
            positionMs * 100L >= durationMs * CONTINUE_HIDE_THRESHOLD_PERCENT
        } else {
            (positionMs.toDouble() / durationMs.toDouble()) >= (CONTINUE_HIDE_THRESHOLD_PERCENT / 100.0)
        }
    }

    /**
     * Genera una clave de ocultación por episodio (solo local en Fonse TV) usando
     * únicamente datos explícitos de episodio: paquete, título, temporada y número o título
     * de episodio. No utiliza internalProviderId ni intentUri por sí solos como respaldo
     * para evitar ocultar toda la serie si el proveedor reutiliza IDs o URIs a nivel de serie.
     */
    fun buildEpisodeDismissKey(
        packageName: String,
        title: String,
        season: String?,
        episode: String?,
        episodeTitle: String?,
        internalProviderId: String? = null,
        intentUri: String? = null
    ): String? {
        val pkg = packageName.trim().lowercase()
        val cleanTitle = title.trim().lowercase()
        if (pkg.isEmpty() || cleanTitle.isEmpty()) return null

        val s = season?.trim().orEmpty()
        val e = episode?.trim().orEmpty()
        val epTitle = episodeTitle?.trim()?.lowercase().orEmpty()
        if (e.isEmpty() && epTitle.isEmpty()) {
            return null
        }

        return "ep|$pkg|$cleanTitle|s=$s|e=$e|t=$epTitle"
    }
}

class TvProviderRepository(private val context: Context) {

    fun hasTvListingsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            PERMISSION_READ_TV_LISTINGS
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun loadWatchNext(
        installedApps: List<AppItem>,
        dismissedEpisodeKeys: Set<String> = emptySet()
    ): List<NativeRecommendation> =
        withContext(Dispatchers.IO) {
            if (!hasTvListingsPermission()) return@withContext emptyList()

            val allowedApps = installedApps
                .filter { !it.isHidden && it.packageName !in StreamingAppCatalog.blockedRecommendationPackages }
                .associateBy { it.packageName }

            if (allowedApps.isEmpty()) return@withContext emptyList()

            val projection = arrayOf(
                TvContractCompat.WatchNextPrograms._ID,
                TvContractCompat.WatchNextPrograms.COLUMN_PACKAGE_NAME,
                TvContractCompat.WatchNextPrograms.COLUMN_TITLE,
                TvContractCompat.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE,
                TvContractCompat.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER,
                TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
                TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_TITLE,
                TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID,
                TvContractCompat.WatchNextPrograms.COLUMN_POSTER_ART_URI,
                TvContractCompat.WatchNextPrograms.COLUMN_INTENT_URI,
                TvContractCompat.WatchNextPrograms.COLUMN_DURATION_MILLIS,
                TvContractCompat.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
                TvContractCompat.WatchNextPrograms.COLUMN_OFFER_PRICE,
                TvContractCompat.WatchNextPrograms.COLUMN_STARTING_PRICE,
                TvContractCompat.WatchNextPrograms.COLUMN_AVAILABILITY
            )

            val results = mutableListOf<NativeRecommendation>()
            runCatching {
                context.contentResolver.query(
                    TvContractCompat.WatchNextPrograms.CONTENT_URI,
                    projection,
                    null,
                    null,
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val pkg = cursor.getStringOrNull(TvContractCompat.WatchNextPrograms.COLUMN_PACKAGE_NAME)
                            ?: continue
                        val app = allowedApps[pkg] ?: continue

                        // Descartar cualquier contenido PPV / de pago adicional
                        if (isPpvItem(cursor)) continue

                        // Excluir Watchlist ("Mi lista") y Novedades ("New"): solo dejar lo que
                        // realmente estás viendo (CONTINUE) o el siguiente episodio (NEXT).
                        val watchNextType = cursor.getIntOrNull(TvContractCompat.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE)
                        if (watchNextType == TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_WATCHLIST ||
                            watchNextType == TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEW
                        ) {
                            continue
                        }

                        val title = cursor.getStringOrNull(TvContractCompat.WatchNextPrograms.COLUMN_TITLE)
                            ?.takeIf { it.isNotBlank() } ?: continue

                        val durationMs = cursor.getLongOrDefault(
                            TvContractCompat.WatchNextPrograms.COLUMN_DURATION_MILLIS,
                            0L
                        )
                        val positionMs = cursor.getLongOrDefault(
                            TvContractCompat.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
                            0L
                        )
                        if (WatchNextFilter.shouldFilterNearCompleteContinue(
                                watchNextType = watchNextType,
                                durationMs = durationMs,
                                positionMs = positionMs
                            )
                        ) {
                            continue
                        }

                        val season = cursor.getStringOrNull(
                            TvContractCompat.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER
                        )?.trim().orEmpty()
                        val episode = cursor.getStringOrNull(
                            TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER
                        )?.trim().orEmpty()
                        val episodeTitle = cursor.getStringOrNull(
                            TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_TITLE
                        )?.trim().orEmpty()
                        val internalProviderId = cursor.getStringOrNull(
                            TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID
                        )?.trim().orEmpty()
                        val intentUri = cursor.getStringOrNull(
                            TvContractCompat.WatchNextPrograms.COLUMN_INTENT_URI
                        )

                        val episodeDismissKey = WatchNextFilter.buildEpisodeDismissKey(
                            packageName = pkg,
                            title = title,
                            season = season,
                            episode = episode,
                            episodeTitle = episodeTitle,
                            internalProviderId = internalProviderId,
                            intentUri = intentUri
                        )
                        if (episodeDismissKey != null && episodeDismissKey in dismissedEpisodeKeys) {
                            continue
                        }

                        val subtitleEs = buildSpanishSubtitle(
                            season = season,
                            episode = episode,
                            durationMs = durationMs,
                            positionMs = positionMs,
                            watchNextType = watchNextType,
                            appName = app.label
                        )

                        results.add(
                            NativeRecommendation(
                                id = cursor.getLongOrDefault(TvContractCompat.WatchNextPrograms._ID, 0L),
                                title = title,
                                subtitle = subtitleEs,
                                packageName = pkg,
                                appName = app.label,
                                posterUrl = cursor.getStringOrNull(TvContractCompat.WatchNextPrograms.COLUMN_POSTER_ART_URI),
                                intentUri = intentUri,
                                durationMs = durationMs,
                                playbackPositionMs = positionMs,
                                episodeDismissKey = episodeDismissKey
                            )
                        )
                    }
                }
            }
            results.distinctBy { "${it.packageName}:${it.title}" }.take(20)
        }

    fun openRecommendation(item: NativeRecommendation): Boolean {
        val uriString = item.intentUri
        if (!uriString.isNullOrBlank()) {
            val parsed = runCatching {
                Intent.parseUri(uriString, Intent.URI_INTENT_SCHEME).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }.getOrNull()
            if (parsed != null) {
                val started = runCatching {
                    context.startActivity(parsed)
                    true
                }.getOrDefault(false)
                if (started) return true
            }
        }
        return StreamingAppCatalog.launchApp(context, item.packageName, item.title)
    }

    private fun buildSpanishSubtitle(
        season: String,
        episode: String,
        durationMs: Long,
        positionMs: Long,
        watchNextType: Int?,
        appName: String
    ): String {
        val pct = if (durationMs > 0L && positionMs > 0L) {
            ((positionMs * 100L) / durationMs).toInt().coerceIn(1, 99)
        } else {
            0
        }

        return when {
            season.isNotEmpty() && episode.isNotEmpty() -> "Temporada $season · Episodio $episode"
            episode.isNotEmpty() -> "Episodio $episode"
            pct > 0 -> "Continuar · $pct % visto"
            watchNextType == TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT ->
                "Siguiente episodio en $appName"
            else -> "Continuar viendo en $appName"
        }
    }

    private fun isPpvItem(cursor: Cursor): Boolean {
        val offerPrice = cursor.getStringOrNull(TvContractCompat.PreviewPrograms.COLUMN_OFFER_PRICE)
        val startingPrice = cursor.getStringOrNull(TvContractCompat.PreviewPrograms.COLUMN_STARTING_PRICE)
        if (!offerPrice.isNullOrBlank() || !startingPrice.isNullOrBlank()) return true
        val availability = cursor.getIntOrNull(TvContractCompat.PreviewPrograms.COLUMN_AVAILABILITY)
        return availability == TvContractCompat.PreviewPrograms.AVAILABILITY_PAID_CONTENT
    }

    private fun Cursor.getStringOrNull(columnName: String): String? {
        val idx = getColumnIndex(columnName)
        if (idx < 0 || isNull(idx)) return null
        return runCatching { getString(idx) }.getOrNull()
    }

    private fun Cursor.getIntOrNull(columnName: String): Int? {
        val idx = getColumnIndex(columnName)
        if (idx < 0 || isNull(idx)) return null
        return runCatching { getInt(idx) }.getOrNull()
    }

    private fun Cursor.getLongOrDefault(columnName: String, default: Long): Long {
        val idx = getColumnIndex(columnName)
        if (idx < 0 || isNull(idx)) return default
        return runCatching { getLong(idx) }.getOrDefault(default)
    }

    companion object {
        const val PERMISSION_READ_TV_LISTINGS = "android.permission.READ_TV_LISTINGS"
    }
}
