package com.minimaltv.launcher.data.tmdb

import com.minimaltv.launcher.data.apps.StreamingAppCatalog
import com.minimaltv.launcher.data.model.AppItem
import com.minimaltv.launcher.data.model.AppRecommendationRow
import com.minimaltv.launcher.data.model.MatchedProvider
import com.minimaltv.launcher.data.model.MediaType
import com.minimaltv.launcher.data.model.NativeRecommendation
import com.minimaltv.launcher.data.model.TmdbConnectionMode
import com.minimaltv.launcher.data.model.TmdbRecommendation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class TmdbFeedResult(
    val perAppRows: List<AppRecommendationRow> = emptyList(),
    val errorMessage: String? = null
)

data class TmdbSearchResult(
    val includedInInstalledApps: List<TmdbRecommendation> = emptyList(),
    val otherMatches: List<TmdbRecommendation> = emptyList(),
    val errorMessage: String? = null
)

/**
 * Consulta TMDB separando estrictamente conexión directa y proxy:
 *  1) Modo DIRECT: envía la clave del usuario únicamente al destino oficial de TMDB (`directBaseUrl`).
 *  2) Modo PROXY: valida la URL del proxy, nunca envía `api_key` ni `Authorization` de TMDB
 *     (ni siquiera si existe una clave guardada del modo directo) y nunca hace fallback silencioso
 *     a TMDB directo cuando el proxy es inválido o está caído.
 *  3) Solo monetización `flatrate` (0 % PPV) en español (`es-MX` con respaldo `es-ES`).
 */
class TmdbRepository internal constructor(
    private val directBaseUrl: String = DEFAULT_TMDB_BASE,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()
) {

    constructor() : this(directBaseUrl = DEFAULT_TMDB_BASE)

    private sealed class EndpointResolution {
        data class Ready(
            val mode: TmdbConnectionMode,
            val baseUrl: String,
            val directApiKeyOnly: String
        ) : EndpointResolution()

        data object NotConfigured : EndpointResolution()
        data class Invalid(val errorMessage: String) : EndpointResolution()
    }

    private fun resolveEndpoint(
        mode: TmdbConnectionMode,
        apiKey: String,
        proxyUrl: String
    ): EndpointResolution {
        return when (mode) {
            TmdbConnectionMode.PROXY -> {
                when (val check = TmdbEndpointValidator.validateProxyUrl(proxyUrl)) {
                    is ProxyValidationResult.Invalid -> EndpointResolution.Invalid(check.errorMessage)
                    is ProxyValidationResult.Valid -> EndpointResolution.Ready(
                        mode = TmdbConnectionMode.PROXY,
                        baseUrl = check.normalizedUrl,
                        // Regla estricta: en modo PROXY jamás se envía la clave TMDB (ni query ni cabecera)
                        directApiKeyOnly = ""
                    )
                }
            }
            TmdbConnectionMode.DIRECT -> {
                val cleanKey = apiKey.trim()
                if (cleanKey.isEmpty()) {
                    EndpointResolution.NotConfigured
                } else {
                    EndpointResolution.Ready(
                        mode = TmdbConnectionMode.DIRECT,
                        baseUrl = directBaseUrl.trimEnd('/'),
                        directApiKeyOnly = cleanKey
                    )
                }
            }
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private var cachedSignature: String? = null
    private var cachedTimestampMs: Long = 0L
    private var cachedFeed: TmdbFeedResult? = null
    private val titleTranslationCache = ConcurrentHashMap<String, String>()

    suspend fun localizeWatchNextTitles(
        mode: TmdbConnectionMode = TmdbConnectionMode.DIRECT,
        apiKey: String,
        proxyUrl: String = "",
        language: String,
        items: List<NativeRecommendation>
    ): List<NativeRecommendation> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext items
        val endpoint = resolveEndpoint(mode, apiKey, proxyUrl) as? EndpointResolution.Ready
            ?: return@withContext items

        coroutineScope {
            items.map { item ->
                async {
                    val cacheKey = "${endpoint.baseUrl}|$language|${item.title.lowercase()}"
                    val localized = titleTranslationCache[cacheKey] ?: lookupSpanishTitle(
                        endpoint = endpoint,
                        language = language,
                        rawTitle = item.title
                    )?.also { titleTranslationCache[cacheKey] = it }

                    if (!localized.isNullOrBlank()) {
                        item.copy(title = localized)
                    } else {
                        item
                    }
                }
            }.awaitAll()
        }
    }

    suspend fun loadRecommendationsByApp(
        mode: TmdbConnectionMode = TmdbConnectionMode.DIRECT,
        apiKey: String,
        proxyUrl: String = "",
        region: String,
        language: String,
        installedApps: List<AppItem>,
        forceRefresh: Boolean = false
    ): TmdbFeedResult = withContext(Dispatchers.IO) {
        val endpoint = when (val resolved = resolveEndpoint(mode, apiKey, proxyUrl)) {
            is EndpointResolution.NotConfigured -> return@withContext TmdbFeedResult()
            is EndpointResolution.Invalid -> return@withContext TmdbFeedResult(errorMessage = resolved.errorMessage)
            is EndpointResolution.Ready -> resolved
        }

        val effectiveLang = language.ifBlank { "es-MX" }
        val streamingApps = installedApps
            .filter { !it.isHidden && it.tmdbProviderIds.isNotEmpty() }
            .distinctBy { it.packageName }

        if (streamingApps.isEmpty()) {
            return@withContext TmdbFeedResult(
                errorMessage = "No se detectaron aplicaciones de suscripción compatibles instaladas."
            )
        }

        val signature = buildString {
            append(endpoint.mode.name).append('|').append(endpoint.baseUrl).append('|')
                .append(endpoint.directApiKeyOnly.hashCode()).append('|')
                .append(region).append('|').append(effectiveLang).append('|')
            append(streamingApps.joinToString(",") { "${it.packageName}:${it.tmdbProviderIds.joinToString("+")}" })
        }
        val now = System.currentTimeMillis()
        if (!forceRefresh && signature == cachedSignature && (now - cachedTimestampMs) < CACHE_TTL_MS) {
            cachedFeed?.let { return@withContext it }
        }

        return@withContext runCatching {
            coroutineScope {
                var firstFailure: Throwable? = null
                val rows = streamingApps.map { app ->
                    async {
                        val spec = StreamingAppCatalog.findByPackage(app.packageName)
                        val displayName = spec?.displayName ?: app.label
                        val providerIdsParam = app.tmdbProviderIds.joinToString("|")
                        val primaryProvider = MatchedProvider(
                            providerId = app.tmdbProviderIds.first(),
                            providerName = displayName,
                            packageName = app.packageName
                        )

                        val moviesDeferred = async {
                            runCatching {
                                discoverForProvider(
                                    endpoint = endpoint,
                                    mediaType = MediaType.MOVIE,
                                    region = region,
                                    language = effectiveLang,
                                    providerIdsParam = providerIdsParam,
                                    provider = primaryProvider,
                                    limit = 8
                                )
                            }.onFailure { if (firstFailure == null) firstFailure = it }.getOrDefault(emptyList())
                        }
                        val seriesDeferred = async {
                            runCatching {
                                discoverForProvider(
                                    endpoint = endpoint,
                                    mediaType = MediaType.TV,
                                    region = region,
                                    language = effectiveLang,
                                    providerIdsParam = providerIdsParam,
                                    provider = primaryProvider,
                                    limit = 8
                                )
                            }.onFailure { if (firstFailure == null) firstFailure = it }.getOrDefault(emptyList())
                        }

                        val movies = moviesDeferred.await()
                        val series = seriesDeferred.await()
                        // Intercalar películas y series populares de esta plataforma
                        val merged = interleave(movies, series).take(14)

                        if (merged.isEmpty()) {
                            null
                        } else {
                            AppRecommendationRow(
                                packageName = app.packageName,
                                appName = displayName,
                                items = merged
                            )
                        }
                    }
                }.awaitAll().filterNotNull()

                if (rows.isEmpty() && firstFailure != null) {
                    return@coroutineScope TmdbFeedResult(
                        errorMessage = formatTransportError(endpoint.mode, firstFailure!!)
                    )
                }

                val feed = TmdbFeedResult(perAppRows = rows)
                cachedSignature = signature
                cachedTimestampMs = now
                cachedFeed = feed
                feed
            }
        }.getOrElse { error ->
            TmdbFeedResult(errorMessage = formatTransportError(endpoint.mode, error))
        }
    }

    private suspend fun discoverForProvider(
        endpoint: EndpointResolution.Ready,
        mediaType: MediaType,
        region: String,
        language: String,
        providerIdsParam: String,
        provider: MatchedProvider,
        limit: Int
    ): List<TmdbRecommendation> = coroutineScope {
        val url = "${endpoint.baseUrl}/discover/${mediaType.apiPath}"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("language", language)
            .addQueryParameter("watch_region", region)
            .addQueryParameter("with_watch_providers", providerIdsParam)
            // SOLO suscripción incluida (flatrate): excluye alquiler (rent) y compra (buy)
            .addQueryParameter("with_watch_monetization_types", "flatrate")
            .addQueryParameter("sort_by", "popularity.desc")
            .addQueryParameter("vote_count.gte", "35")
            .addQueryParameter("include_adult", "false")
            .addQueryParameter("page", "1")
            .apply {
                if (endpoint.mode == TmdbConnectionMode.DIRECT &&
                    endpoint.directApiKeyOnly.isNotBlank() &&
                    !isBearerToken(endpoint.directApiKeyOnly)
                ) {
                    addQueryParameter("api_key", endpoint.directApiKeyOnly)
                }
            }
            .build()

        val body = executeGet(url.toString(), endpoint)
        val parsed = json.decodeFromString<TmdbDiscoverResponse>(body)

        parsed.results.take(limit).map { dto ->
            async {
                var localizedTitle = (dto.title ?: dto.name).orEmpty().trim()
                var localizedOverview = dto.overview.orEmpty().trim()

                // Si TMDB no tiene sinopsis en es-MX, consultar respaldo en español general (es-ES)
                if (localizedOverview.isBlank() && language != "es-ES") {
                    val fallback = fetchSpanishFallbackDetails(endpoint, mediaType, dto.id)
                    if (fallback != null) {
                        if (localizedTitle.isBlank()) {
                            localizedTitle = (fallback.title ?: fallback.name).orEmpty().trim()
                        }
                        if (!fallback.overview.isNullOrBlank()) {
                            localizedOverview = fallback.overview.trim()
                        }
                    }
                }

                val date = (dto.releaseDate ?: dto.firstAirDate).orEmpty()
                val year = date.take(4)

                TmdbRecommendation(
                    id = dto.id,
                    title = localizedTitle.ifBlank { "Sin título" },
                    overview = localizedOverview.ifBlank { "Sin descripción disponible en español." },
                    mediaType = mediaType,
                    posterUrl = dto.posterPath?.let { "$POSTER_BASE$it" },
                    backdropUrl = dto.backdropPath?.let { "$BACKDROP_BASE$it" },
                    releaseYear = year,
                    voteAverage = dto.voteAverage ?: 0.0,
                    availableInstalledApps = listOf(provider)
                )
            }
        }.awaitAll()
    }

    private fun interleave(
        first: List<TmdbRecommendation>,
        second: List<TmdbRecommendation>
    ): List<TmdbRecommendation> {
        val result = ArrayList<TmdbRecommendation>(first.size + second.size)
        val max = maxOf(first.size, second.size)
        for (i in 0 until max) {
            if (i < first.size) result.add(first[i])
            if (i < second.size) result.add(second[i])
        }
        return result
    }

    /**
     * Búsqueda universal en TMDB (películas y series en español) cruzada contra las suscripciones
     * `flatrate` (0 % PPV) de las aplicaciones realmente instaladas en el televisor.
     */
    suspend fun searchUniversal(
        mode: TmdbConnectionMode = TmdbConnectionMode.DIRECT,
        apiKey: String,
        proxyUrl: String = "",
        region: String,
        language: String,
        query: String,
        installedApps: List<AppItem>
    ): TmdbSearchResult = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) return@withContext TmdbSearchResult()

        val endpoint = when (val resolved = resolveEndpoint(mode, apiKey, proxyUrl)) {
            is EndpointResolution.NotConfigured -> return@withContext TmdbSearchResult(
                errorMessage = "Configura una clave TMDB propia o un proxy en Ajustes para buscar en catálogo."
            )
            is EndpointResolution.Invalid -> return@withContext TmdbSearchResult(
                errorMessage = resolved.errorMessage
            )
            is EndpointResolution.Ready -> resolved
        }

        val effectiveLang = language.ifBlank { "es-MX" }
        val installedByProviderId = HashMap<Int, MatchedProvider>()
        installedApps
            .filter { !it.isHidden && it.tmdbProviderIds.isNotEmpty() }
            .forEach { app ->
                val displayName = StreamingAppCatalog.findByPackage(app.packageName)?.displayName ?: app.label
                app.tmdbProviderIds.forEach { pid ->
                    installedByProviderId.putIfAbsent(
                        pid,
                        MatchedProvider(
                            providerId = pid,
                            providerName = displayName,
                            packageName = app.packageName
                        )
                    )
                }
            }

        return@withContext runCatching {
            val url = "${endpoint.baseUrl}/search/multi"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("query", cleanQuery)
                .addQueryParameter("language", effectiveLang)
                .addQueryParameter("include_adult", "false")
                .addQueryParameter("page", "1")
                .apply {
                    if (endpoint.mode == TmdbConnectionMode.DIRECT &&
                        endpoint.directApiKeyOnly.isNotBlank() &&
                        !isBearerToken(endpoint.directApiKeyOnly)
                    ) {
                        addQueryParameter("api_key", endpoint.directApiKeyOnly)
                    }
                }
                .build()

            val body = executeGet(url.toString(), endpoint)
            val parsed = json.decodeFromString<TmdbDiscoverResponse>(body)
            val candidates = parsed.results
                .filter { it.mediaType == "movie" || it.mediaType == "tv" }
                .take(10)

            coroutineScope {
                val enriched = candidates.map { dto ->
                    async {
                        val type = if (dto.mediaType == "tv") MediaType.TV else MediaType.MOVIE
                        val flatrateIds = fetchFlatrateProviderIds(
                            endpoint = endpoint,
                            mediaType = type,
                            id = dto.id,
                            region = region
                        )
                        val matchedApps = flatrateIds
                            .mapNotNull { installedByProviderId[it] }
                            .distinctBy { it.packageName }

                        var title = (dto.title ?: dto.name).orEmpty().trim()
                        var overview = dto.overview.orEmpty().trim()
                        if (overview.isBlank() && effectiveLang != "es-ES") {
                            val fallback = fetchSpanishFallbackDetails(endpoint, type, dto.id)
                            if (fallback != null) {
                                if (title.isBlank()) title = (fallback.title ?: fallback.name).orEmpty().trim()
                                if (!fallback.overview.isNullOrBlank()) overview = fallback.overview.trim()
                            }
                        }

                        TmdbRecommendation(
                            id = dto.id,
                            title = title.ifBlank { "Sin título" },
                            overview = overview.ifBlank { "Sin descripción disponible en español." },
                            mediaType = type,
                            posterUrl = dto.posterPath?.let { "$POSTER_BASE$it" },
                            backdropUrl = dto.backdropPath?.let { "$BACKDROP_BASE$it" },
                            releaseYear = (dto.releaseDate ?: dto.firstAirDate).orEmpty().take(4),
                            voteAverage = dto.voteAverage ?: 0.0,
                            availableInstalledApps = matchedApps
                        )
                    }
                }.awaitAll()

                val (included, others) = enriched.partition { it.availableInstalledApps.isNotEmpty() }
                TmdbSearchResult(
                    includedInInstalledApps = included,
                    otherMatches = others
                )
            }
        }.getOrElse { error ->
            TmdbSearchResult(errorMessage = formatTransportError(endpoint.mode, error))
        }
    }

    private fun fetchFlatrateProviderIds(
        endpoint: EndpointResolution.Ready,
        mediaType: MediaType,
        id: Int,
        region: String
    ): List<Int> {
        val url = "${endpoint.baseUrl}/${mediaType.apiPath}/$id/watch/providers"
            .toHttpUrl()
            .newBuilder()
            .apply {
                if (endpoint.mode == TmdbConnectionMode.DIRECT &&
                    endpoint.directApiKeyOnly.isNotBlank() &&
                    !isBearerToken(endpoint.directApiKeyOnly)
                ) {
                    addQueryParameter("api_key", endpoint.directApiKeyOnly)
                }
            }
            .build()

        return runCatching {
            val body = executeGet(url.toString(), endpoint)
            val parsed = json.decodeFromString<TmdbWatchProvidersResponse>(body)
            val country = parsed.results[region.uppercase()] ?: return emptyList()
            // Exclusivamente flatrate (suscripción incluida): 0 % alquiler/compra (PPV)
            country.flatrate.map { it.providerId }
        }.getOrDefault(emptyList())
    }

    private fun lookupSpanishTitle(
        endpoint: EndpointResolution.Ready,
        language: String,
        rawTitle: String
    ): String? {
        val url = "${endpoint.baseUrl}/search/multi"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("query", rawTitle)
            .addQueryParameter("language", language)
            .addQueryParameter("include_adult", "false")
            .addQueryParameter("page", "1")
            .apply {
                if (endpoint.mode == TmdbConnectionMode.DIRECT &&
                    endpoint.directApiKeyOnly.isNotBlank() &&
                    !isBearerToken(endpoint.directApiKeyOnly)
                ) {
                    addQueryParameter("api_key", endpoint.directApiKeyOnly)
                }
            }
            .build()

        return runCatching {
            val body = executeGet(url.toString(), endpoint)
            val parsed = json.decodeFromString<TmdbDiscoverResponse>(body)
            val first = parsed.results.firstOrNull() ?: return null
            (first.title ?: first.name)?.trim()?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun fetchSpanishFallbackDetails(
        endpoint: EndpointResolution.Ready,
        mediaType: MediaType,
        id: Int
    ): TmdbMediaDto? {
        val url = "${endpoint.baseUrl}/${mediaType.apiPath}/$id"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("language", "es-ES")
            .apply {
                if (endpoint.mode == TmdbConnectionMode.DIRECT &&
                    endpoint.directApiKeyOnly.isNotBlank() &&
                    !isBearerToken(endpoint.directApiKeyOnly)
                ) {
                    addQueryParameter("api_key", endpoint.directApiKeyOnly)
                }
            }
            .build()

        return runCatching {
            val body = executeGet(url.toString(), endpoint)
            json.decodeFromString<TmdbMediaDto>(body)
        }.getOrNull()
    }

    private fun executeGet(url: String, endpoint: EndpointResolution.Ready): String {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
        if (endpoint.mode == TmdbConnectionMode.DIRECT &&
            endpoint.directApiKeyOnly.isNotBlank() &&
            isBearerToken(endpoint.directApiKeyOnly)
        ) {
            reqBuilder.header("Authorization", "Bearer ${endpoint.directApiKeyOnly}")
        }
        client.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            return response.body?.string().orEmpty()
        }
    }

    private fun formatTransportError(mode: TmdbConnectionMode, error: Throwable): String {
        val detail = error.message?.take(80)?.ifBlank { "error de red" } ?: "error de red"
        return when (mode) {
            TmdbConnectionMode.PROXY ->
                "No se pudo conectar con tu proxy TMDB ($detail). Revisa la URL en Ajustes."
            TmdbConnectionMode.DIRECT ->
                "No se pudo consultar TMDB ($detail). Verifica tu conexión o tu clave en Ajustes."
        }
    }

    private fun isBearerToken(apiKey: String): Boolean {
        return apiKey.length > 60 && apiKey.contains(".")
    }

    companion object {
        private const val DEFAULT_TMDB_BASE = "https://api.themoviedb.org/3"
        private const val POSTER_BASE = "https://image.tmdb.org/t/p/w342"
        private const val BACKDROP_BASE = "https://image.tmdb.org/t/p/w780"
        private const val CACHE_TTL_MS = 30L * 60L * 1000L
    }
}

@Serializable
private data class TmdbDiscoverResponse(
    val results: List<TmdbMediaDto> = emptyList()
)

@Serializable
private data class TmdbMediaDto(
    val id: Int = 0,
    @SerialName("media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null
)

@Serializable
private data class TmdbWatchProvidersResponse(
    val results: Map<String, TmdbCountryProvidersDto> = emptyMap()
)

@Serializable
private data class TmdbCountryProvidersDto(
    val flatrate: List<TmdbProviderDto> = emptyList()
)

@Serializable
private data class TmdbProviderDto(
    @SerialName("provider_id") val providerId: Int = 0
)
