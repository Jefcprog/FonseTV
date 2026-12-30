package com.minimaltv.launcher

import android.content.Intent
import com.minimaltv.launcher.data.model.AppItem
import com.minimaltv.launcher.data.model.LauncherPrefs
import com.minimaltv.launcher.data.model.MediaType
import com.minimaltv.launcher.data.model.NativeRecommendation
import com.minimaltv.launcher.data.model.TmdbConnectionMode
import com.minimaltv.launcher.data.model.TmdbRecommendation
import com.minimaltv.launcher.ui.LauncherTab
import com.minimaltv.launcher.ui.LauncherUiState
import com.minimaltv.launcher.ui.hasPendingHomeReset
import com.minimaltv.launcher.ui.markHomeResetHandled
import com.minimaltv.launcher.ui.markInitialHomeFocusApplied
import com.minimaltv.launcher.ui.resetStateForHome
import com.minimaltv.launcher.ui.shouldApplyInitialHomeFocus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeNavigationTest {

    @Test
    fun homeIntentOnNewIntentWithoutTabExtraReturnsToHome() {
        val action = resolveIncomingIntentAction(
            action = Intent.ACTION_MAIN,
            categories = setOf(Intent.CATEGORY_HOME, Intent.CATEGORY_DEFAULT),
            openTabExtra = null,
            isNewIntent = true
        )
        assertEquals(IncomingIntentAction.ReturnToHome, action)
    }

    @Test
    fun explicitOpenTabExtraPreservesTargetTabEvenWithMainHomeAction() {
        val action = resolveIncomingIntentAction(
            action = Intent.ACTION_MAIN,
            categories = setOf(Intent.CATEGORY_HOME),
            openTabExtra = LauncherTab.SEARCH.name,
            isNewIntent = true
        )
        assertEquals(IncomingIntentAction.OpenTab(LauncherTab.SEARCH), action)
    }

    @Test
    fun nonHomeIntentsWithoutExtraAreIgnored() {
        assertEquals(
            IncomingIntentAction.Ignore,
            resolveIncomingIntentAction(
                action = Intent.ACTION_MAIN,
                categories = setOf(Intent.CATEGORY_LAUNCHER),
                openTabExtra = null,
                isNewIntent = true
            )
        )
        assertEquals(
            IncomingIntentAction.Ignore,
            resolveIncomingIntentAction(
                action = Intent.ACTION_VIEW,
                categories = null,
                openTabExtra = null,
                isNewIntent = true
            )
        )
        assertEquals(
            IncomingIntentAction.Ignore,
            resolveIncomingIntentAction(
                action = Intent.ACTION_MAIN,
                categories = setOf(Intent.CATEGORY_HOME),
                openTabExtra = null,
                isNewIntent = false
            )
        )
    }

    @Test
    fun resetStateForHomeClosesDialogsAndOrganizeWithoutAlteringPrefs() {
        val savedPrefs = LauncherPrefs(
            tmdbMode = TmdbConnectionMode.PROXY,
            tmdbProxyUrl = "http://192.168.100.90/1"
        )
        val app = AppItem(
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
        val tmdbItem = TmdbRecommendation(
            id = 1,
            title = "Demo",
            overview = "Resumen",
            mediaType = MediaType.MOVIE,
            posterUrl = null,
            backdropUrl = null,
            releaseYear = "2024",
            voteAverage = 8.0,
            availableInstalledApps = emptyList()
        )
        val wnItem = NativeRecommendation(
            id = 5L,
            title = "The Detective Is Already Dead",
            subtitle = "Temporada 2 · Episodio 12",
            packageName = "com.crunchyroll.crunchyroid",
            appName = "Crunchyroll",
            posterUrl = null,
            intentUri = "crunchyroll://watch/G212",
            durationMs = 1_440_000L,
            playbackPositionMs = 500_000L,
            episodeDismissKey = "ep|com.crunchyroll.crunchyroid|the detective is already dead|s=2|e=12|t="
        )
        val dirtyState = LauncherUiState(
            activeTab = LauncherTab.SETTINGS,
            prefs = savedPrefs,
            showTmdbConfigDialog = true,
            selectedAppForMenu = app,
            selectedWatchNextForMenu = wnItem,
            selectedTmdbItem = tmdbItem,
            isEditMode = true,
            reorderingPackage = app.packageName,
            homeResetNonce = 2
        )

        val reset = resetStateForHome(dirtyState)

        assertEquals(LauncherTab.HOME, reset.activeTab)
        assertFalse(reset.showTmdbConfigDialog)
        assertNull(reset.selectedAppForMenu)
        assertNull(reset.selectedWatchNextForMenu)
        assertNull(reset.selectedTmdbItem)
        assertFalse(reset.isEditMode)
        assertNull(reset.reorderingPackage)
        assertEquals(3, reset.homeResetNonce)
        assertEquals(savedPrefs, reset.prefs)
    }

    @Test
    fun consumedHomeResetDoesNotRepeatOnNormalTabReturnAndSecondHomePressIsProcessed() {
        val app = AppItem(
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
        val initial = LauncherUiState(activeTab = LauncherTab.SETTINGS, homeApps = listOf(app))
        assertFalse(hasPendingHomeReset(initial))

        // Primer evento de Casa desde Ajustes: queda pendiente hasta que Inicio lo procese
        val afterFirstHome = resetStateForHome(initial)
        assertEquals(LauncherTab.HOME, afterFirstHome.activeTab)
        assertTrue(hasPendingHomeReset(afterFirstHome))

        // Inicio procesa y marca como atendido el nonce 1
        val afterFirstHandled = markHomeResetHandled(afterFirstHome, afterFirstHome.homeResetNonce)
        assertFalse(hasPendingHomeReset(afterFirstHandled))
        assertFalse(shouldApplyInitialHomeFocus(afterFirstHandled))

        // Navegación normal por pestañas (Inicio -> Ajustes -> Inicio) sin pulsar Casa:
        // el evento anterior NO debe repetirse ni re-disparar el foco inicial de arranque
        val normalBackToHome = afterFirstHandled
            .copy(activeTab = LauncherTab.SETTINGS)
            .copy(activeTab = LauncherTab.HOME)
        assertFalse(hasPendingHomeReset(normalBackToHome))
        assertFalse(shouldApplyInitialHomeFocus(normalBackToHome))

        // Segundo evento de Casa: sí debe procesarse de nuevo
        val afterSecondHome = resetStateForHome(normalBackToHome.copy(activeTab = LauncherTab.SEARCH))
        assertEquals(LauncherTab.HOME, afterSecondHome.activeTab)
        assertEquals(2, afterSecondHome.homeResetNonce)
        assertEquals(1, afterSecondHome.handledHomeResetNonce)
        assertTrue(hasPendingHomeReset(afterSecondHome))

        // Un nonce antiguo no retrocede el estado consumido
        val ignoredStale = markHomeResetHandled(afterSecondHome, 1)
        assertTrue(hasPendingHomeReset(ignoredStale))

        // Al atender el segundo evento, vuelve a quedar consumido
        val afterSecondHandled = markHomeResetHandled(afterSecondHome, afterSecondHome.homeResetNonce)
        assertFalse(hasPendingHomeReset(afterSecondHandled))
        assertEquals(2, afterSecondHandled.handledHomeResetNonce)
    }

    @Test
    fun initialHomeFocusAppliesOnlyOnceWhenAppsBecomeAvailable() {
        val app = AppItem(
            packageName = "com.netflix.ninja",
            label = "Netflix",
            banner = null,
            icon = null,
            isPinned = false,
            isHidden = false,
            isSystemApp = false,
            isStreamingApp = true,
            tmdbProviderIds = listOf(8)
        )
        val emptyBoot = LauncherUiState(activeTab = LauncherTab.HOME, homeApps = emptyList())
        assertFalse(shouldApplyInitialHomeFocus(emptyBoot))

        val loadedBoot = emptyBoot.copy(homeApps = listOf(app))
        assertTrue(shouldApplyInitialHomeFocus(loadedBoot))

        val afterApplied = markInitialHomeFocusApplied(loadedBoot)
        assertFalse(shouldApplyInitialHomeFocus(afterApplied))
    }

    @Test
    fun topBarScrollToTopIsOneShotAndDoesNotRepeatOrCarryOverAcrossTabs() {
        var state = HomeTopBarScrollState()
        assertFalse(state.hasPendingScrollToTop)

        // Foco en contenido de Inicio y subida a la barra superior -> dispara solicitud única
        state = state.onContentFocusGained(contentTab = LauncherTab.HOME, activeTab = LauncherTab.HOME)
        assertTrue(state.homeContentHadFocus)

        state = state.onTopBarFocusGained(activeTab = LauncherTab.HOME)
        assertFalse(state.homeContentHadFocus)
        assertTrue(state.hasPendingScrollToTop)
        assertEquals(1, state.scrollToTopNonce)

        // Una vez atendida en Inicio, volver por pestañas NO repite el evento anterior
        state = state.onScrollToTopHandled(state.scrollToTopNonce)
        assertFalse(state.hasPendingScrollToTop)

        state = state.onActiveTabChanged(LauncherTab.SETTINGS)
        state = state.onActiveTabChanged(LauncherTab.HOME)
        assertFalse(state.hasPendingScrollToTop)

        // Si queda una solicitud pendiente al salir de Inicio, se descarta y no se arrastra al regresar
        state = state.onContentFocusGained(contentTab = LauncherTab.HOME, activeTab = LauncherTab.HOME)
        state = state.onTopBarFocusGained(activeTab = LauncherTab.HOME)
        assertTrue(state.hasPendingScrollToTop)
        assertEquals(2, state.scrollToTopNonce)

        state = state.onActiveTabChanged(LauncherTab.SETTINGS)
        assertFalse(state.homeContentHadFocus)
        assertFalse(state.hasPendingScrollToTop)

        state = state.onActiveTabChanged(LauncherTab.HOME)
        assertFalse(state.hasPendingScrollToTop)

        // Una nueva subida real del contenido a la barra en Inicio sí vuelve a solicitar scroll al tope
        state = state.onContentFocusGained(contentTab = LauncherTab.HOME, activeTab = LauncherTab.HOME)
        state = state.onTopBarFocusGained(activeTab = LauncherTab.HOME)
        assertTrue(state.hasPendingScrollToTop)
        assertEquals(3, state.scrollToTopNonce)
    }

    @Test
    fun outgoingHomeContentDuringAnimatedContentDoesNotReEnableHomeContentHadFocus() {
        val leftHome = HomeTopBarScrollState()
            .onContentFocusGained(contentTab = LauncherTab.HOME, activeTab = LauncherTab.HOME)
            .onActiveTabChanged(LauncherTab.SETTINGS)
        assertFalse(leftHome.homeContentHadFocus)

        // Durante la transición saliente de AnimatedContent (contentTab = HOME, activeTab = SETTINGS),
        // el foco en el contenido saliente no debe volver a marcar homeContentHadFocus
        val duringExit = leftHome.onContentFocusGained(
            contentTab = LauncherTab.HOME,
            activeTab = LauncherTab.SETTINGS
        )
        assertFalse(duringExit.homeContentHadFocus)
        assertFalse(duringExit.onTopBarFocusGained(LauncherTab.HOME).hasPendingScrollToTop)
    }
}
