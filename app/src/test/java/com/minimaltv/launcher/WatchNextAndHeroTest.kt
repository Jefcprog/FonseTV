package com.minimaltv.launcher

import androidx.compose.ui.focus.FocusRequester
import androidx.tvprovider.media.tv.TvContractCompat
import com.minimaltv.launcher.data.model.AppRecommendationRow
import com.minimaltv.launcher.data.model.MediaType
import com.minimaltv.launcher.data.model.NativeRecommendation
import com.minimaltv.launcher.data.model.TmdbRecommendation
import com.minimaltv.launcher.data.tvprovider.WatchNextFilter
import com.minimaltv.launcher.ui.components.AttachedFocusRequesterState
import com.minimaltv.launcher.ui.components.HeroCarouselAction
import com.minimaltv.launcher.ui.components.SelectLongPressTracker
import com.minimaltv.launcher.ui.components.buildHeroCarouselEntries
import com.minimaltv.launcher.ui.components.stepHeroIndex
import com.minimaltv.launcher.ui.screens.DialogSelectKeyGuard
import com.minimaltv.launcher.ui.screens.resolveHeroDownTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchNextAndHeroTest {

    @Test
    fun continueThreshold95FiltersAtThresholdAndKeepsJustBelow() {
        val continueType = TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE
        val durationMs = 1_440_000L // 24 min exactos; 95 % = 1_368_000 ms

        // Justo por debajo del 95 % -> se conserva
        assertFalse(
            WatchNextFilter.shouldFilterNearCompleteContinue(
                watchNextType = continueType,
                durationMs = durationMs,
                positionMs = 1_367_999L
            )
        )
        // Exactamente en el 95 % -> se filtra
        assertTrue(
            WatchNextFilter.shouldFilterNearCompleteContinue(
                watchNextType = continueType,
                durationMs = durationMs,
                positionMs = 1_368_000L
            )
        )
        // Por encima del 95 % y al 100 % -> se filtra
        assertTrue(
            WatchNextFilter.shouldFilterNearCompleteContinue(
                watchNextType = continueType,
                durationMs = durationMs,
                positionMs = 1_430_000L
            )
        )
        assertTrue(
            WatchNextFilter.shouldFilterNearCompleteContinue(
                watchNextType = continueType,
                durationMs = durationMs,
                positionMs = durationMs
            )
        )
    }

    @Test
    fun continueThresholdKeepsCardsWithMissingInvalidProgressOrNonContinueType() {
        val continueType = TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE
        val nextType = TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT

        // Sin duración válida o posición inválida -> conservar
        assertFalse(WatchNextFilter.shouldFilterNearCompleteContinue(continueType, 0L, 1_000L))
        assertFalse(WatchNextFilter.shouldFilterNearCompleteContinue(continueType, -10L, 1_000L))
        assertFalse(WatchNextFilter.shouldFilterNearCompleteContinue(continueType, 1_000_000L, -1L))
        assertFalse(WatchNextFilter.shouldFilterNearCompleteContinue(continueType, 1_000_000L, 0L))

        // Tipos distintos a CONTINUE (p. ej. NEXT o null) -> conservar incluso al 98 %
        assertFalse(WatchNextFilter.shouldFilterNearCompleteContinue(nextType, 1_000_000L, 980_000L))
        assertFalse(WatchNextFilter.shouldFilterNearCompleteContinue(null, 1_000_000L, 980_000L))
    }

    @Test
    fun episodeDismissKeyDistinguishesEpisodesEvenWithSharedProviderIdAndRejectsAmbiguousEntries() {
        // 1. Dos episodios distintos con el MISMO internalProviderId (ID de serie) -> claves distintas
        val sharedPidEp12 = WatchNextFilter.buildEpisodeDismissKey(
            packageName = "com.crunchyroll.crunchyroid",
            title = "The Detective Is Already Dead",
            season = "2",
            episode = "12",
            episodeTitle = null,
            internalProviderId = "CR_SERIES_999",
            intentUri = "crunchyroll://series/G999"
        )
        val sharedPidEp13 = WatchNextFilter.buildEpisodeDismissKey(
            packageName = "com.crunchyroll.crunchyroid",
            title = "The Detective Is Already Dead",
            season = "2",
            episode = "13",
            episodeTitle = null,
            internalProviderId = "CR_SERIES_999",
            intentUri = "crunchyroll://series/G999"
        )
        assertNotNull(sharedPidEp12)
        assertNotNull(sharedPidEp13)
        assertNotEquals(sharedPidEp12, sharedPidEp13)

        // 2. Dos episodios distintos diferenciados por episodeTitle con el mismo providerId
        val epTitleA = WatchNextFilter.buildEpisodeDismissKey(
            packageName = "com.disney.disneyplus",
            title = "How I Met Your Mother",
            season = "1",
            episode = null,
            episodeTitle = "Piloto",
            internalProviderId = "HIMYM_SERIES",
            intentUri = "https://www.disneyplus.com/series/himym"
        )
        val epTitleB = WatchNextFilter.buildEpisodeDismissKey(
            packageName = "com.disney.disneyplus",
            title = "How I Met Your Mother",
            season = "1",
            episode = null,
            episodeTitle = "La jirafa púrpura",
            internalProviderId = "HIMYM_SERIES",
            intentUri = "https://www.disneyplus.com/series/himym"
        )
        assertNotNull(epTitleA)
        assertNotNull(epTitleB)
        assertNotEquals(epTitleA, epTitleB)

        // 3. URI de serie SIN datos explícitos de episodio -> null (no ocultar serie entera)
        val seriesUriOnly = WatchNextFilter.buildEpisodeDismissKey(
            packageName = "com.disney.disneyplus",
            title = "How I Met Your Mother",
            season = null,
            episode = null,
            episodeTitle = null,
            internalProviderId = null,
            intentUri = "https://www.disneyplus.com/series/himym"
        )
        assertNull(seriesUriOnly)

        // 4. internalProviderId solo SIN datos explícitos de episodio -> null
        val providerIdOnly = WatchNextFilter.buildEpisodeDismissKey(
            packageName = "com.crunchyroll.crunchyroid",
            title = "The Detective Is Already Dead",
            season = "2",
            episode = null,
            episodeTitle = null,
            internalProviderId = "CR_SERIES_999",
            intentUri = null
        )
        assertNull(providerIdOnly)

        // 5. Solo app + título de serie -> null
        val seriesTitleOnly = WatchNextFilter.buildEpisodeDismissKey(
            packageName = "com.crunchyroll.crunchyroid",
            title = "The Detective Is Already Dead",
            season = null,
            episode = null,
            episodeTitle = null,
            internalProviderId = null,
            intentUri = null
        )
        assertNull(seriesTitleOnly)
    }

    @Test
    fun selectLongPressTrackerHandlesShortPressLongPressAndDialogFocusTakeover() {
        val tracker = SelectLongPressTracker()

        // 1. Toque corto: no dispara longPress y permite onClick
        assertEquals(false to false, tracker.onSelectKeyEvent(isKeyDown = true, isKeyUp = false, repeatCount = 0))
        assertTrue(tracker.shouldAllowClick())
        assertEquals(false to false, tracker.onSelectKeyEvent(isKeyDown = false, isKeyUp = true, repeatCount = 0))
        assertTrue(tracker.shouldAllowClick())

        // 2. Pulsación larga con KeyUp recibido por la tarjeta: dispara una sola vez y bloquea onClick
        assertEquals(false to false, tracker.onSelectKeyEvent(isKeyDown = true, isKeyUp = false, repeatCount = 0))
        assertEquals(true to true, tracker.onSelectKeyEvent(isKeyDown = true, isKeyUp = false, repeatCount = 1))
        assertFalse(tracker.shouldAllowClick())
        assertEquals(true to false, tracker.onSelectKeyEvent(isKeyDown = true, isKeyUp = false, repeatCount = 2))
        assertEquals(true to false, tracker.onSelectKeyEvent(isKeyDown = false, isKeyUp = true, repeatCount = 0))
        assertTrue(tracker.shouldAllowClick())

        // 3. Pulsación larga donde el diálogo toma el foco antes de KeyUp (tarjeta no recibe KeyUp):
        // al perder foco o al iniciar la siguiente pulsación, el primer toque corto siguiente funciona
        assertEquals(false to false, tracker.onSelectKeyEvent(isKeyDown = true, isKeyUp = false, repeatCount = 0))
        assertEquals(true to true, tracker.onSelectKeyEvent(isKeyDown = true, isKeyUp = false, repeatCount = 1))
        assertFalse(tracker.shouldAllowClick())
        tracker.onFocusLost()
        assertTrue(tracker.shouldAllowClick())
        assertEquals(false to false, tracker.onSelectKeyEvent(isKeyDown = true, isKeyUp = false, repeatCount = 0))
        assertEquals(false to false, tracker.onSelectKeyEvent(isKeyDown = false, isKeyUp = true, repeatCount = 0))
        assertTrue(tracker.shouldAllowClick())

        // 4. Incluso sin onFocusLost ni KeyUp previo, un KeyDown nuevo (repeatCount == 0) reinicia el estado
        assertEquals(false to false, tracker.onSelectKeyEvent(isKeyDown = true, isKeyUp = false, repeatCount = 0))
        assertEquals(true to true, tracker.onSelectKeyEvent(isKeyDown = true, isKeyUp = false, repeatCount = 1))
        assertFalse(tracker.shouldAllowClick())
        assertEquals(false to false, tracker.onSelectKeyEvent(isKeyDown = true, isKeyUp = false, repeatCount = 0))
        assertTrue(tracker.shouldAllowClick())
        assertEquals(false to false, tracker.onSelectKeyEvent(isKeyDown = false, isKeyUp = true, repeatCount = 0))
    }

    @Test
    fun dialogSelectKeyGuardConsumesTrailingRepeatsAndKeyUpThenAllowsFreshShortPress() {
        val guard = DialogSelectKeyGuard()

        // El diálogo acaba de abrirse por pulsación larga: llegan repeticiones y luego KeyUp -> todo se consume
        assertTrue(guard.shouldConsumeSelectEvent(isKeyDown = true, isKeyUp = false, repeatCount = 2))
        assertTrue(guard.shouldConsumeSelectEvent(isKeyDown = true, isKeyUp = false, repeatCount = 3))
        assertTrue(guard.shouldConsumeSelectEvent(isKeyDown = false, isKeyUp = true, repeatCount = 0))

        // Siguiente toque corto deliberado dentro del diálogo (KeyDown repeatCount == 0 + KeyUp) -> pasa normal
        assertFalse(guard.shouldConsumeSelectEvent(isKeyDown = true, isKeyUp = false, repeatCount = 0))
        assertFalse(guard.shouldConsumeSelectEvent(isKeyDown = false, isKeyUp = true, repeatCount = 0))

        // Un KeyUp huérfano posterior sin nuevo KeyDown(0) vuelve a consumirse
        assertTrue(guard.shouldConsumeSelectEvent(isKeyDown = false, isKeyUp = true, repeatCount = 0))
    }

    @Test
    fun heroCarouselBuildsActionableItemsAndStepsCleanly() {
        // Sin contenido disponible -> lista vacía (evita destino de foco muerto en Inicio)
        assertTrue(buildHeroCarouselEntries(emptyList(), emptyList()).isEmpty())
        assertEquals(0, stepHeroIndex(0, 1, 0))
        assertEquals(0, stepHeroIndex(0, 1, 1))

        val wn1 = NativeRecommendation(
            id = 10L,
            title = "O11CE",
            subtitle = "Temporada 1 · Episodio 2",
            packageName = "com.disney.disneyplus",
            appName = "Disney+",
            posterUrl = null,
            intentUri = "https://disneyplus.com/v/1",
            durationMs = 1_500_000L,
            playbackPositionMs = 300_000L,
            episodeDismissKey = "ep|com.disney.disneyplus|o11ce|s=1|e=2|t="
        )
        val wn2 = NativeRecommendation(
            id = 11L,
            title = "Tougen Anki",
            subtitle = "Temporada 1 · Episodio 7",
            packageName = "com.crunchyroll.crunchyroid",
            appName = "Crunchyroll",
            posterUrl = null,
            intentUri = "crunchyroll://watch/7",
            durationMs = 1_440_000L,
            playbackPositionMs = 500_000L,
            episodeDismissKey = "ep|com.crunchyroll.crunchyroid|tougen anki|s=1|e=7|t="
        )
        val tmdbItem = TmdbRecommendation(
            id = 99,
            title = "Dune",
            overview = "Sinopsis",
            mediaType = MediaType.MOVIE,
            posterUrl = null,
            backdropUrl = null,
            releaseYear = "2021",
            voteAverage = 8.1,
            availableInstalledApps = emptyList()
        )
        val tmdbRows = listOf(
            AppRecommendationRow(
                packageName = "com.wbd.stream",
                appName = "HBO Max",
                items = listOf(tmdbItem)
            )
        )

        val entries = buildHeroCarouselEntries(listOf(wn1, wn2), tmdbRows)
        assertEquals(3, entries.size)
        assertTrue(entries[0].action is HeroCarouselAction.OpenNative)
        assertTrue(entries[1].action is HeroCarouselAction.OpenNative)
        assertTrue(entries[2].action is HeroCarouselAction.OpenTmdb)

        // Navegación cíclica ◀ / ▶
        assertEquals(1, stepHeroIndex(0, 1, 3))
        assertEquals(2, stepHeroIndex(1, 1, 3))
        assertEquals(0, stepHeroIndex(2, 1, 3))
        assertEquals(2, stepHeroIndex(0, -1, 3))
        assertEquals(1, stepHeroIndex(2, -1, 3))
    }

    @Test
    fun attachedFocusRequesterStateFallsBackToDefaultWhenDetachedOrEmptyAndHandlesOverlappingSwap() {
        val state = AttachedFocusRequesterState()
        val firstItem = FocusRequester()

        // Lista vacía o antes de adjuntar -> no devuelve un FocusRequester sin inicializar
        assertFalse(state.isAttached)
        assertSame(FocusRequester.Default, state.resolveOrDefault(firstItem))

        // Primer ítem entra en composición -> devuelve firstItem
        state.onNodeAttached()
        assertTrue(state.isAttached)
        assertSame(firstItem, state.resolveOrDefault(firstItem))

        // Fila desplazada horizontalmente (ítem 0 sale de composición) -> vuelve a Default
        state.onNodeDetached()
        assertFalse(state.isAttached)
        assertSame(FocusRequester.Default, state.resolveOrDefault(firstItem))

        // Detach extra defensivo no deja contador negativo
        state.onNodeDetached()
        assertEquals(0, state.attachedNodeCount)

        // Intercambio solapado (nuevo ítem 0 o nueva pestaña adjunta antes de que el anterior se desadjunte)
        state.onNodeAttached()
        state.onNodeAttached()
        state.onNodeDetached()
        assertTrue(state.isAttached)
        assertEquals(1, state.attachedNodeCount)
        assertSame(firstItem, state.resolveOrDefault(firstItem))
    }

    @Test
    fun heroDownTargetUsesAppsRowOnlyWhenAppsExistAndRowIsAttached() {
        val appsRow = FocusRequester()

        // Con apps y fila adjunta -> apunta a appsRowFocusRequester
        assertSame(
            appsRow,
            resolveHeroDownTarget(
                hasApps = true,
                appsRowAttached = true,
                appsRowFocusRequester = appsRow
            )
        )

        // Fila sin apps -> deja que Compose resuelva (p. ej. "Organizar") sin apuntar forzado
        assertSame(
            FocusRequester.Default,
            resolveHeroDownTarget(
                hasApps = false,
                appsRowAttached = true,
                appsRowFocusRequester = appsRow
            )
        )

        // Fila aún no adjunta -> evita requester sin inicializar
        assertSame(
            FocusRequester.Default,
            resolveHeroDownTarget(
                hasApps = true,
                appsRowAttached = false,
                appsRowFocusRequester = appsRow
            )
        )
    }
}
