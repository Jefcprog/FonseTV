package com.minimaltv.launcher.data.tmdb

import com.minimaltv.launcher.BuildConfig
import com.minimaltv.launcher.data.model.AppItem
import com.minimaltv.launcher.data.model.NativeRecommendation
import com.minimaltv.launcher.data.model.TmdbConnectionMode
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class TmdbRepositoryTest {

    private val dummyV3Key = "DUMMY_TEST_TMDB_KEY_0000111122223333"
    private val dummyBearerToken =
        "DUMMY.BEARER.TOKEN.00001111222233334444555566667777888899990000111122223333"

    private val sampleApps = listOf(
        AppItem(
            packageName = "com.netflix.ninja",
            label = "Netflix",
            banner = null,
            icon = null,
            isPinned = false,
            isHidden = false,
            isSystemApp = false,
            isStreamingApp = true,
            tmdbProviderIds = listOf(8)
        ),
        AppItem(
            packageName = "com.spotify.tv.android",
            label = "Spotify",
            banner = null,
            icon = null,
            isPinned = false,
            isHidden = false,
            isSystemApp = false,
            isStreamingApp = true,
            tmdbProviderIds = emptyList()
        )
    )

    private fun fastClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()

    @Test
    fun releaseBuildNeverEmbedsTmdbKeyOrProxy() {
        if (!BuildConfig.DEBUG) {
            assertEquals("", BuildConfig.DEFAULT_TMDB_API_KEY)
            assertEquals("", BuildConfig.DEFAULT_TMDB_PROXY_URL)
        }
    }

    @Test
    fun directModeV3KeySentOnlyToOfficialDirectEndpoint() = runTest {
        val directServer = MockWebServer()
        val proxyServer = MockWebServer()
        directServer.dispatcher = okTmdbDispatcher()
        directServer.start()
        proxyServer.start()
        try {
            val repo = TmdbRepository(
                directBaseUrl = directServer.url("/3").toString(),
                client = fastClient()
            )
            val result = repo.searchUniversal(
                mode = TmdbConnectionMode.DIRECT,
                apiKey = dummyV3Key,
                proxyUrl = proxyServer.url("/3").toString(),
                region = "EC",
                language = "es-MX",
                query = "Dune",
                installedApps = sampleApps
            )

            assertNull(result.errorMessage)
            assertEquals(1, result.includedInInstalledApps.size)
            assertEquals("Dune", result.includedInInstalledApps.first().title)
            assertEquals(0, proxyServer.requestCount)
            assertTrue(directServer.requestCount >= 2)

            repeat(directServer.requestCount) {
                val req = directServer.takeRequest(1, TimeUnit.SECONDS)!!
                assertEquals(dummyV3Key, req.requestUrl?.queryParameter("api_key"))
                assertNull(req.getHeader("Authorization"))
            }
        } finally {
            directServer.shutdown()
            proxyServer.shutdown()
        }
    }

    @Test
    fun directModeBearerTokenSentInAuthorizationHeaderOnlyToDirectEndpoint() = runTest {
        val directServer = MockWebServer()
        directServer.dispatcher = okTmdbDispatcher()
        directServer.start()
        try {
            val repo = TmdbRepository(
                directBaseUrl = directServer.url("/3").toString(),
                client = fastClient()
            )
            val feed = repo.loadRecommendationsByApp(
                mode = TmdbConnectionMode.DIRECT,
                apiKey = dummyBearerToken,
                proxyUrl = "",
                region = "EC",
                language = "es-MX",
                installedApps = sampleApps,
                forceRefresh = true
            )

            assertNull(feed.errorMessage)
            assertEquals(1, feed.perAppRows.size)
            assertTrue(directServer.requestCount >= 2)
            repeat(directServer.requestCount) {
                val req = directServer.takeRequest(1, TimeUnit.SECONDS)!!
                assertNull(req.requestUrl?.queryParameter("api_key"))
                assertEquals("Bearer $dummyBearerToken", req.getHeader("Authorization"))
                assertEquals("flatrate", req.requestUrl?.queryParameter("with_watch_monetization_types"))
                assertEquals("EC", req.requestUrl?.queryParameter("watch_region"))
            }
        } finally {
            directServer.shutdown()
        }
    }

    @Test
    fun validatorAcceptsHttpsAndLocalPrivateHttp() {
        val httpsCheck = TmdbEndpointValidator.validateProxyUrl("https://MI-PROXY.workers.dev:443/3/")
        assertTrue(httpsCheck is ProxyValidationResult.Valid)
        assertEquals("https://mi-proxy.workers.dev/3", (httpsCheck as ProxyValidationResult.Valid).normalizedUrl)

        val lanCheck = TmdbEndpointValidator.validateProxyUrl("http://192.168.100.50:8787/3/")
        assertTrue(lanCheck is ProxyValidationResult.Valid)
        assertEquals("http://192.168.100.50:8787/3", (lanCheck as ProxyValidationResult.Valid).normalizedUrl)

        val lanOneCheck = TmdbEndpointValidator.validateProxyUrl("http://192.168.100.90/1")
        assertTrue(lanOneCheck is ProxyValidationResult.Valid)
        assertEquals("http://192.168.100.90/1", (lanOneCheck as ProxyValidationResult.Valid).normalizedUrl)

        val lanCanonicalCheck = TmdbEndpointValidator.validateProxyUrl("HTTP://192.168.100.90:80/1/")
        assertTrue(lanCanonicalCheck is ProxyValidationResult.Valid)
        assertEquals("http://192.168.100.90/1", (lanCanonicalCheck as ProxyValidationResult.Valid).normalizedUrl)

        val loopbackCheck = TmdbEndpointValidator.validateProxyUrl("http://127.0.0.1:8080/3")
        assertTrue(loopbackCheck is ProxyValidationResult.Valid)
        assertEquals("http://127.0.0.1:8080/3", (loopbackCheck as ProxyValidationResult.Valid).normalizedUrl)
    }

    @Test
    fun validatorRejectsMalformedSchemeSeparatorsAndNonPrivateHttp() {
        val rejectedInputs = listOf(
            "http://192.169.100.90/1",
            "http:192.169.100.90/1",
            "http://192.169.100.90/3",
            "http:192.168.100.90/1",
            "http:/192.168.100.90/1",
            "http:///192.168.100.90/1",
            "http:\\192.168.100.90/1",
            "http:\\\\192.168.100.90/1",
            "http:/\\192.168.100.90/1",
            "http:\\/192.168.100.90/1",
            "http://\\192.168.100.90/1",
            "http://192.168.100.90\\1",
            "https:mi-proxy.workers.dev/3",
            "https:///mi-proxy.workers.dev/3",
            "http://",
            "https://",
            "http:///"
        )

        for (bad in rejectedInputs) {
            assertTrue(
                "validateProxyUrl debe rechazar '$bad'",
                TmdbEndpointValidator.validateProxyUrl(bad) is ProxyValidationResult.Invalid
            )
            assertTrue(
                "evaluateFormSubmission(PROXY) debe rechazar '$bad'",
                TmdbEndpointValidator.evaluateFormSubmission(
                    selectedMode = TmdbConnectionMode.PROXY,
                    proxyInput = bad,
                    apiKeyInput = dummyV3Key,
                    hasExistingDirectKey = true
                ) is TmdbFormSaveDecision.ValidationError
            )
        }

        // Control privado RFC 1918 válido en formulario PROXY
        assertEquals(
            TmdbFormSaveDecision.SaveProxy("http://192.168.100.90/1"),
            TmdbEndpointValidator.evaluateFormSubmission(
                selectedMode = TmdbConnectionMode.PROXY,
                proxyInput = "http://192.168.100.90/1",
                apiKeyInput = dummyV3Key,
                hasExistingDirectKey = true
            )
        )
    }

    @Test
    fun directModeFormSaveIgnoresOldOrInvalidProxyUrl() {
        // Caso 1: clave nueva ficticia + URL de proxy antigua inválida -> debe guardar en DIRECT sin error
        val withNewKey = TmdbEndpointValidator.evaluateFormSubmission(
            selectedMode = TmdbConnectionMode.DIRECT,
            proxyInput = "http://proxy-antiguo-invalido.com/3",
            apiKeyInput = "  $dummyV3Key  ",
            hasExistingDirectKey = false
        )
        assertEquals(TmdbFormSaveDecision.SaveDirect(dummyV3Key), withNewKey)

        // Caso 2: clave ya guardada + campo vacío + URL de proxy inválida -> debe permitir volver a DIRECT
        val keepingExistingKey = TmdbEndpointValidator.evaluateFormSubmission(
            selectedMode = TmdbConnectionMode.DIRECT,
            proxyInput = "no-es-una-url",
            apiKeyInput = "",
            hasExistingDirectKey = true
        )
        assertEquals(TmdbFormSaveDecision.SaveDirect(""), keepingExistingKey)

        // Caso 3: sin clave nueva ni guardada -> error pidiendo clave (nunca pide URL)
        val missingKey = TmdbEndpointValidator.evaluateFormSubmission(
            selectedMode = TmdbConnectionMode.DIRECT,
            proxyInput = "https://proxy-valido.example.com/3",
            apiKeyInput = "   ",
            hasExistingDirectKey = false
        )
        assertTrue(missingKey is TmdbFormSaveDecision.ValidationError)
        assertFalse((missingKey as TmdbFormSaveDecision.ValidationError).message.contains("URL", ignoreCase = true))
    }

    @Test
    fun proxyModeFormSaveValidatesUrlAndIgnoresDirectKey() {
        val valid = TmdbEndpointValidator.evaluateFormSubmission(
            selectedMode = TmdbConnectionMode.PROXY,
            proxyInput = "https://mi-proxy.workers.dev/3/",
            apiKeyInput = dummyV3Key,
            hasExistingDirectKey = true
        )
        assertEquals(TmdbFormSaveDecision.SaveProxy("https://mi-proxy.workers.dev/3"), valid)

        val invalid = TmdbEndpointValidator.evaluateFormSubmission(
            selectedMode = TmdbConnectionMode.PROXY,
            proxyInput = "http://publico-sin-tls.example.com/3",
            apiKeyInput = dummyV3Key,
            hasExistingDirectKey = true
        )
        assertTrue(invalid is TmdbFormSaveDecision.ValidationError)
    }

    @Test
    fun resolveInitialModeRespectsExplicitProxyAndValidatesLegacyFallback() {
        // Modo explícito PROXY guardado: debe conservarse incluso si la URL es inválida (incluyendo URL heredada sin //) o vacía
        assertEquals(
            TmdbConnectionMode.PROXY,
            TmdbEndpointValidator.resolveInitialMode(
                savedModeRaw = "PROXY",
                effectiveProxy = "http://viejo-invalido.com/3"
            )
        )
        assertEquals(
            TmdbConnectionMode.PROXY,
            TmdbEndpointValidator.resolveInitialMode(
                savedModeRaw = "PROXY",
                effectiveProxy = "http:192.168.100.90/1"
            )
        )
        assertEquals(
            TmdbConnectionMode.PROXY,
            TmdbEndpointValidator.resolveInitialMode(
                savedModeRaw = "PROXY",
                effectiveProxy = ""
            )
        )
        // Modo explícito DIRECT guardado: debe conservarse aunque exista URL de proxy válida
        assertEquals(
            TmdbConnectionMode.DIRECT,
            TmdbEndpointValidator.resolveInitialMode(
                savedModeRaw = "DIRECT",
                effectiveProxy = "https://mi-proxy.workers.dev/3"
            )
        )
        // Sin modo guardado (heredado): URL válida -> PROXY; URL inválida o vacía -> DIRECT
        assertEquals(
            TmdbConnectionMode.PROXY,
            TmdbEndpointValidator.resolveInitialMode(
                savedModeRaw = null,
                effectiveProxy = "https://mi-proxy.workers.dev/3"
            )
        )
        assertEquals(
            TmdbConnectionMode.DIRECT,
            TmdbEndpointValidator.resolveInitialMode(
                savedModeRaw = null,
                effectiveProxy = "http://viejo-invalido.com/3"
            )
        )
        assertEquals(
            TmdbConnectionMode.DIRECT,
            TmdbEndpointValidator.resolveInitialMode(
                savedModeRaw = null,
                effectiveProxy = "http:192.168.100.90/1"
            )
        )
        assertEquals(
            TmdbConnectionMode.DIRECT,
            TmdbEndpointValidator.resolveInitialMode(
                savedModeRaw = null,
                effectiveProxy = ""
            )
        )
    }

    @Test
    fun proxyModeNeverForwardsTmdbKeyInUrlOrHeadersEvenWhenDirectKeyExists() = runTest {
        val directServer = MockWebServer()
        val proxyServer = MockWebServer()
        proxyServer.dispatcher = okTmdbDispatcher()
        directServer.start(InetAddress.getByName("127.0.0.1"), 0)
        proxyServer.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val repo = TmdbRepository(
                directBaseUrl = "http://127.0.0.1:${directServer.port}/3",
                client = fastClient()
            )
            val proxyBase = "http://127.0.0.1:${proxyServer.port}/3"

            // Probar tanto con clave v3 guardada como con Bearer guardado en modo directo
            for (savedDirectKey in listOf(dummyV3Key, dummyBearerToken)) {
                val feed = repo.loadRecommendationsByApp(
                    mode = TmdbConnectionMode.PROXY,
                    apiKey = savedDirectKey,
                    proxyUrl = proxyBase,
                    region = "EC",
                    language = "es-MX",
                    installedApps = sampleApps,
                    forceRefresh = true
                )
                assertNull(feed.errorMessage)
                assertEquals(1, feed.perAppRows.size)

                val search = repo.searchUniversal(
                    mode = TmdbConnectionMode.PROXY,
                    apiKey = savedDirectKey,
                    proxyUrl = proxyBase,
                    region = "EC",
                    language = "es-MX",
                    query = "Dune",
                    installedApps = sampleApps
                )
                assertNull(search.errorMessage)
                assertEquals(1, search.includedInInstalledApps.size)

                val localized = repo.localizeWatchNextTitles(
                    mode = TmdbConnectionMode.PROXY,
                    apiKey = savedDirectKey,
                    proxyUrl = proxyBase,
                    language = "es-MX",
                    items = listOf(
                        NativeRecommendation(
                            id = 1L,
                            title = "Dune",
                            subtitle = "Continuar",
                            packageName = "com.netflix.ninja",
                            appName = "Netflix",
                            posterUrl = null,
                            intentUri = null,
                            durationMs = 1000L,
                            playbackPositionMs = 200L
                        )
                    )
                )
                assertEquals("Dune", localized.first().title)
            }

            // Ninguna petición pudo ir al servidor directo
            assertEquals(0, directServer.requestCount)
            assertTrue(proxyServer.requestCount >= 6)

            // Ninguna petición al proxy puede llevar api_key, Authorization ni la clave ficticia
            repeat(proxyServer.requestCount) {
                val req = proxyServer.takeRequest(1, TimeUnit.SECONDS)!!
                val fullUrl = req.requestUrl.toString()
                assertNull("El proxy NO debe recibir api_key", req.requestUrl?.queryParameter("api_key"))
                assertNull("El proxy NO debe recibir Authorization de TMDB", req.getHeader("Authorization"))
                assertFalse("La URL del proxy no debe contener la clave v3", fullUrl.contains(dummyV3Key))
                assertFalse("La URL del proxy no debe contener el Bearer", fullUrl.contains(dummyBearerToken))
            }
        } finally {
            directServer.shutdown()
            proxyServer.shutdown()
        }
    }

    @Test
    fun invalidProxyUrlFailsClearlyWithoutFallingBackToDirect() = runTest {
        val directServer = MockWebServer()
        directServer.dispatcher = okTmdbDispatcher()
        directServer.start()
        try {
            val repo = TmdbRepository(
                directBaseUrl = directServer.url("/3").toString(),
                client = fastClient()
            )
            val badUrls = listOf(
                "",
                "   ",
                "http://public-proxy.example.com/3",
                "http://192.169.100.90/1",
                "http:192.169.100.90/1",
                "http:192.168.100.90/1",
                "http:///192.168.100.90/1",
                "ftp://192.168.100.5/3",
                "https://user:pass@proxy.example.com/3",
                "https://proxy.example.com/3?api_key=leak",
                "no-es-una-url"
            )

            for (bad in badUrls) {
                assertTrue("Debe rechazar '$bad'", TmdbEndpointValidator.validateProxyUrl(bad) is ProxyValidationResult.Invalid)

                val feed = repo.loadRecommendationsByApp(
                    mode = TmdbConnectionMode.PROXY,
                    apiKey = dummyV3Key,
                    proxyUrl = bad,
                    region = "EC",
                    language = "es-MX",
                    installedApps = sampleApps,
                    forceRefresh = true
                )
                assertNotNull("Feed debe reportar error para '$bad'", feed.errorMessage)
                assertTrue(feed.perAppRows.isEmpty())

                val search = repo.searchUniversal(
                    mode = TmdbConnectionMode.PROXY,
                    apiKey = dummyV3Key,
                    proxyUrl = bad,
                    region = "EC",
                    language = "es-MX",
                    query = "Dune",
                    installedApps = sampleApps
                )
                assertNotNull("Búsqueda debe reportar error para '$bad'", search.errorMessage)
                assertTrue(search.includedInInstalledApps.isEmpty())
            }

            // Cero fallback silencioso al servidor TMDB directo
            assertEquals(0, directServer.requestCount)
        } finally {
            directServer.shutdown()
        }
    }

    @Test
    fun downProxyReturnsClearErrorWithoutFallingBackToDirect() = runTest {
        val directServer = MockWebServer()
        val failingProxy = MockWebServer()
        directServer.dispatcher = okTmdbDispatcher()
        failingProxy.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return MockResponse().setResponseCode(503).setBody("Service Unavailable")
            }
        }
        directServer.start(InetAddress.getByName("127.0.0.1"), 0)
        failingProxy.start(InetAddress.getByName("127.0.0.1"), 0)
        val proxyUrl503 = "http://127.0.0.1:${failingProxy.port}/3"
        try {
            val repo = TmdbRepository(
                directBaseUrl = "http://127.0.0.1:${directServer.port}/3",
                client = fastClient()
            )

            // Caso 1: proxy devuelve 503
            val search503 = repo.searchUniversal(
                mode = TmdbConnectionMode.PROXY,
                apiKey = dummyV3Key,
                proxyUrl = proxyUrl503,
                region = "EC",
                language = "es-MX",
                query = "Dune",
                installedApps = sampleApps
            )
            assertNotNull(search503.errorMessage)
            assertTrue(search503.errorMessage!!.contains("proxy", ignoreCase = true))
            assertEquals(0, directServer.requestCount)

            val feed503 = repo.loadRecommendationsByApp(
                mode = TmdbConnectionMode.PROXY,
                apiKey = dummyV3Key,
                proxyUrl = proxyUrl503,
                region = "EC",
                language = "es-MX",
                installedApps = sampleApps,
                forceRefresh = true
            )
            assertNotNull(feed503.errorMessage)
            assertTrue(feed503.errorMessage!!.contains("proxy", ignoreCase = true))
            assertEquals(0, directServer.requestCount)

            // Caso 2: proxy completamente caído (puerto cerrado)
            failingProxy.shutdown()
            val searchDown = repo.searchUniversal(
                mode = TmdbConnectionMode.PROXY,
                apiKey = dummyV3Key,
                proxyUrl = proxyUrl503,
                region = "EC",
                language = "es-MX",
                query = "Dune",
                installedApps = sampleApps
            )
            assertNotNull(searchDown.errorMessage)
            assertTrue(searchDown.errorMessage!!.contains("proxy", ignoreCase = true))
            assertEquals(0, directServer.requestCount)
        } finally {
            directServer.shutdown()
            runCatching { failingProxy.shutdown() }
        }
    }

    @Test
    fun localAppSearchWorksOfflineAndWithoutTmdb() = runTest {
        val matchesSpot = TmdbEndpointValidator.filterLocalApps(sampleApps, "spot")
        assertEquals(1, matchesSpot.size)
        assertEquals("com.spotify.tv.android", matchesSpot.first().packageName)

        val matchesPkg = TmdbEndpointValidator.filterLocalApps(sampleApps, "ninja")
        assertEquals(1, matchesPkg.size)
        assertEquals("Netflix", matchesPkg.first().label)

        // Sin credenciales TMDB, búsqueda de catálogo informa claramente sin fallar
        val repo = TmdbRepository(client = fastClient())
        val unconfigured = repo.searchUniversal(
            mode = TmdbConnectionMode.DIRECT,
            apiKey = "",
            proxyUrl = "",
            region = "EC",
            language = "es-MX",
            query = "Dune",
            installedApps = sampleApps
        )
        assertNotNull(unconfigured.errorMessage)
        assertTrue(unconfigured.includedInInstalledApps.isEmpty())
    }

    private fun okTmdbDispatcher(): Dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
                path.contains("/watch/providers") -> MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"results":{"EC":{"flatrate":[{"provider_id":8}],"rent":[{"provider_id":2}],"buy":[{"provider_id":3}]}}}""")
                path.contains("/search/multi") -> MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"results":[{"id":438631,"media_type":"movie","title":"Dune","overview":"Sinopsis en español.","release_date":"2021-09-15","vote_average":7.8}]}""")
                path.contains("/discover/") -> MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"results":[{"id":438631,"title":"Dune","overview":"Sinopsis en español.","release_date":"2021-09-15","vote_average":7.8}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
    }
}
