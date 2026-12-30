package com.minimaltv.launcher.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.minimaltv.launcher.data.apps.InstalledAppsRepository
import com.minimaltv.launcher.data.apps.StreamingAppCatalog
import com.minimaltv.launcher.data.inputs.TvInputsRepository
import com.minimaltv.launcher.data.media.NowPlayingMonitor
import com.minimaltv.launcher.data.media.NowPlayingState
import com.minimaltv.launcher.data.model.AppItem
import com.minimaltv.launcher.data.model.AppRecommendationRow
import com.minimaltv.launcher.data.model.LauncherPrefs
import com.minimaltv.launcher.data.model.NativeChannelRow
import com.minimaltv.launcher.data.model.NativeRecommendation
import com.minimaltv.launcher.data.model.NightModeLevel
import com.minimaltv.launcher.data.model.OverlayCorner
import com.minimaltv.launcher.data.model.TmdbConnectionMode
import com.minimaltv.launcher.data.model.TmdbRecommendation
import com.minimaltv.launcher.data.model.TvInputItem
import com.minimaltv.launcher.data.prefs.LauncherPreferencesRepository
import com.minimaltv.launcher.data.system.SystemStatsProvider
import com.minimaltv.launcher.data.system.SystemStatsSnapshot
import com.minimaltv.launcher.data.tmdb.ProxyValidationResult
import com.minimaltv.launcher.data.tmdb.TmdbEndpointValidator
import com.minimaltv.launcher.data.tmdb.TmdbRepository
import com.minimaltv.launcher.data.tvprovider.TvProviderRepository
import com.minimaltv.launcher.overlay.NightModeOverlayService
import com.minimaltv.launcher.overlay.RemoteShortcutAccessibilityService
import com.minimaltv.launcher.overlay.SystemStatsOverlayService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LauncherTab(val label: String) {
    HOME("Inicio"),
    SEARCH("Buscar"),
    APPS("Aplicaciones"),
    INPUTS("Entradas"),
    SETTINGS("Ajustes")
}

data class LauncherUiState(
    val activeTab: LauncherTab = LauncherTab.HOME,
    val prefs: LauncherPrefs = LauncherPrefs(),
    val allApps: List<AppItem> = emptyList(),
    val visibleApps: List<AppItem> = emptyList(),
    val homeApps: List<AppItem> = emptyList(),
    val detectedStreamingApps: List<AppItem> = emptyList(),
    val tvInputs: List<TvInputItem> = emptyList(),
    val hasTvListingsPermission: Boolean = false,
    val watchNext: List<NativeRecommendation> = emptyList(),
    val nativeChannels: List<NativeChannelRow> = emptyList(),
    val perAppRecommendations: List<AppRecommendationRow> = emptyList(),
    val tmdbLoading: Boolean = false,
    val tmdbError: String? = null,
    val searchQuery: String = "",
    val searchLoading: Boolean = false,
    val searchError: String? = null,
    val searchMatchingApps: List<AppItem> = emptyList(),
    val searchIncludedResults: List<TmdbRecommendation> = emptyList(),
    val searchOtherResults: List<TmdbRecommendation> = emptyList(),
    val selectedAppForMenu: AppItem? = null,
    val selectedWatchNextForMenu: NativeRecommendation? = null,
    val selectedTmdbItem: TmdbRecommendation? = null,
    val showTmdbConfigDialog: Boolean = false,
    val showHiddenInAppsTab: Boolean = false,
    val isEditMode: Boolean = false,
    val reorderingPackage: String? = null,
    val systemStats: SystemStatsSnapshot = SystemStatsSnapshot(),
    val canDrawOverlays: Boolean = false,
    val isRemoteShortcutActive: Boolean = false,
    val nowPlaying: NowPlayingState = NowPlayingState(),
    val homeResetNonce: Int = 0,
    val handledHomeResetNonce: Int = 0,
    val initialHomeFocusApplied: Boolean = false
)

internal fun resetStateForHome(state: LauncherUiState): LauncherUiState = state.copy(
    activeTab = LauncherTab.HOME,
    showTmdbConfigDialog = false,
    selectedTmdbItem = null,
    selectedAppForMenu = null,
    selectedWatchNextForMenu = null,
    isEditMode = false,
    reorderingPackage = null,
    homeResetNonce = state.homeResetNonce + 1
)

internal fun hasPendingHomeReset(state: LauncherUiState): Boolean =
    state.homeResetNonce > state.handledHomeResetNonce

internal fun markHomeResetHandled(state: LauncherUiState, handledNonce: Int): LauncherUiState =
    if (handledNonce > state.handledHomeResetNonce) {
        state.copy(
            handledHomeResetNonce = handledNonce,
            initialHomeFocusApplied = true
        )
    } else {
        state
    }

internal fun shouldApplyInitialHomeFocus(state: LauncherUiState): Boolean =
    !state.initialHomeFocusApplied && state.homeApps.isNotEmpty()

internal fun markInitialHomeFocusApplied(state: LauncherUiState): LauncherUiState =
    if (!state.initialHomeFocusApplied) state.copy(initialHomeFocusApplied = true) else state

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefsRepo = LauncherPreferencesRepository(appContext)
    private val appsRepo = InstalledAppsRepository(appContext)
    private val inputsRepo = TvInputsRepository(appContext)
    private val tvProviderRepo = TvProviderRepository(appContext)
    private val tmdbRepo = TmdbRepository()
    private val nowPlayingMonitor = (application as com.minimaltv.launcher.FonseTvApplication).sharedNowPlayingMonitor

    private val _uiState = MutableStateFlow(LauncherUiState())
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            prefsRepo.prefsFlow.collectLatest { prefs ->
                val canOverlay = Settings.canDrawOverlays(appContext)
                val shortcutActive = RemoteShortcutAccessibilityService.isEnabled(appContext)
                _uiState.update {
                    it.copy(
                        prefs = prefs,
                        canDrawOverlays = canOverlay,
                        isRemoteShortcutActive = shortcutActive,
                        systemStats = SystemStatsProvider.capture(appContext)
                    )
                }
                syncOverlayService(prefs, canOverlay)
                refreshAll(forceTmdb = false)
            }
        }

        viewModelScope.launch {
            nowPlayingMonitor.state.collectLatest { mediaState ->
                _uiState.update { it.copy(nowPlaying = mediaState) }
            }
        }

        // Actualiza estadísticas de RAM, almacenamiento y red cada 1,5 s mientras se visualizan los Ajustes
        viewModelScope.launch {
            while (true) {
                delay(1500L)
                if (_uiState.value.activeTab == LauncherTab.SETTINGS) {
                    refreshSystemStats()
                }
            }
        }
    }

    fun selectTab(tab: LauncherTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == LauncherTab.SETTINGS) {
            refreshSystemStats()
        }
    }

    fun returnToHome() {
        _uiState.update(::resetStateForHome)
    }

    fun markHomeResetHandled(handledNonce: Int) {
        _uiState.update { markHomeResetHandled(it, handledNonce) }
    }

    fun markInitialHomeFocusApplied() {
        _uiState.update(::markInitialHomeFocusApplied)
    }

    fun refreshSystemStats() {
        val canOverlay = Settings.canDrawOverlays(appContext)
        val shortcutActive = RemoteShortcutAccessibilityService.isEnabled(appContext)
        nowPlayingMonitor.refresh()
        _uiState.update {
            it.copy(
                systemStats = SystemStatsProvider.capture(appContext),
                canDrawOverlays = canOverlay,
                isRemoteShortcutActive = shortcutActive
            )
        }
        syncOverlayService(_uiState.value.prefs, canOverlay)
    }

    fun toggleMediaPlayPause() = nowPlayingMonitor.togglePlayPause()

    fun skipMediaNext() = nowPlayingMonitor.skipNext()

    fun skipMediaPrevious() = nowPlayingMonitor.skipPrevious()

    fun openNowPlayingApp() {
        val pkg = _uiState.value.nowPlaying.packageName
        if (pkg.isNotBlank()) {
            launchApp(pkg)
        }
    }

    override fun onCleared() {
        super.onCleared()
    }

    private fun syncOverlayService(prefs: LauncherPrefs, canOverlay: Boolean) {
        if (prefs.overlayEnabled && canOverlay) {
            SystemStatsOverlayService.start(appContext, prefs.overlayCorner)
        } else {
            SystemStatsOverlayService.stop(appContext)
        }
        if (prefs.nightModeLevel != NightModeLevel.OFF && canOverlay) {
            NightModeOverlayService.apply(appContext, prefs.nightModeLevel)
        } else {
            NightModeOverlayService.apply(appContext, NightModeLevel.OFF)
        }
    }

    fun refreshAll(forceTmdb: Boolean = false) {
        viewModelScope.launch {
            val prefs = _uiState.value.prefs
            val hasPerm = tvProviderRepo.hasTvListingsPermission()
            val apps = appsRepo.loadApps(
                pinnedPackages = prefs.pinnedPackages,
                hiddenPackages = prefs.hiddenPackages,
                unhiddenPackages = prefs.unhiddenPackages
            )
            val visible = apps.filter { !it.isHidden }
            val streaming = visible.filter { it.isStreamingApp }
            val homeRow = visible
            val inputs = inputsRepo.loadInputs()

            _uiState.update {
                it.copy(
                    allApps = apps,
                    visibleApps = visible,
                    homeApps = homeRow,
                    detectedStreamingApps = streaming,
                    tvInputs = inputs,
                    hasTvListingsPermission = hasPerm
                )
            }

            // 1. Cargar únicamente "Seguir viendo" (sin Watchlist ni Recommended For You)
            //    y localizar los títulos al español de Latinoamérica si alguna app los envió en inglés.
            if (prefs.showNativeRows && hasPerm) {
                val rawWatchNext = tvProviderRepo.loadWatchNext(
                    installedApps = apps,
                    dismissedEpisodeKeys = prefs.dismissedWatchNextKeys
                )
                val localizedWatchNext = if (prefs.hasTmdbSource) {
                    tmdbRepo.localizeWatchNextTitles(
                        mode = prefs.tmdbMode,
                        apiKey = prefs.tmdbApiKey,
                        proxyUrl = prefs.tmdbProxyUrl,
                        language = prefs.language,
                        items = rawWatchNext
                    )
                } else {
                    rawWatchNext
                }
                _uiState.update {
                    it.copy(
                        watchNext = localizedWatchNext,
                        nativeChannels = emptyList()
                    )
                }
            } else {
                _uiState.update {
                    it.copy(watchNext = emptyList(), nativeChannels = emptyList())
                }
            }

            // 2. Cargar recomendaciones por cada app instalada (solo suscripción / flatrate, cero PPV)
            if (prefs.showTmdbRows && (prefs.hasTmdbSource || prefs.tmdbMode == TmdbConnectionMode.PROXY)) {
                _uiState.update { it.copy(tmdbLoading = true, tmdbError = null) }
                val feed = tmdbRepo.loadRecommendationsByApp(
                    mode = prefs.tmdbMode,
                    apiKey = prefs.tmdbApiKey,
                    proxyUrl = prefs.tmdbProxyUrl,
                    region = prefs.region,
                    language = prefs.language,
                    installedApps = apps,
                    forceRefresh = forceTmdb
                )
                _uiState.update {
                    it.copy(
                        perAppRecommendations = feed.perAppRows,
                        tmdbLoading = false,
                        tmdbError = feed.errorMessage
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        perAppRecommendations = emptyList(),
                        tmdbLoading = false,
                        tmdbError = null
                    )
                }
            }
        }
    }

    fun launchApp(packageName: String, titleHint: String? = null) {
        val wasMusicPlaying = _uiState.value.nowPlaying.isPlaying ||
            com.minimaltv.launcher.data.media.SpotifyBackgroundGuard.isSpotifyPlayingInBackground
        val isStreamingVideo = StreamingAppCatalog.findByPackage(packageName) != null

        // Si el usuario vuelve a Spotify mientras ya está vivo en segundo plano,
        // intentar primero reanudar su sesión directa sin reiniciar la app desde cero.
        val resumedDirect = if (titleHint.isNullOrBlank()) {
            nowPlayingMonitor.tryResumeSessionActivity(packageName)
        } else {
            false
        }
        if (!resumedDirect) {
            StreamingAppCatalog.launchApp(appContext, packageName, titleHint)
        }

        // Si Spotify estaba reproduciendo y el usuario abrió un juego (no una app de video/streaming),
        // si el juego pausó Spotify al pedir AudioFocus en el arranque, reanudarlo automáticamente en segundo plano.
        if (wasMusicPlaying && !isStreamingVideo &&
            packageName != com.minimaltv.launcher.data.media.SpotifyBackgroundGuard.SPOTIFY_PACKAGE
        ) {
            viewModelScope.launch {
                delay(1800L)
                nowPlayingMonitor.refresh()
                delay(250L)
                if (!_uiState.value.nowPlaying.isPlaying) {
                    nowPlayingMonitor.togglePlayPause()
                }
            }
        }
    }

    fun openNativeRecommendation(item: NativeRecommendation) {
        tvProviderRepo.openRecommendation(item)
    }

    fun openTrailer(title: String) {
        StreamingAppCatalog.openTrailerInYouTube(appContext, title)
    }

    fun updateSearchQuery(query: String) {
        val trimmed = query.trim()
        val matchingApps = TmdbEndpointValidator.filterLocalApps(_uiState.value.visibleApps, trimmed)
        _uiState.update {
            it.copy(
                searchQuery = query,
                searchMatchingApps = matchingApps,
                searchError = null
            )
        }
        if (trimmed.length >= 3) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                delay(450L)
                executeUniversalSearch(trimmed)
            }
        } else if (trimmed.isEmpty()) {
            searchJob?.cancel()
            _uiState.update {
                it.copy(
                    searchLoading = false,
                    searchIncludedResults = emptyList(),
                    searchOtherResults = emptyList()
                )
            }
        }
    }

    fun submitUniversalSearch(query: String) {
        val trimmed = query.trim()
        updateSearchQuery(trimmed)
        if (trimmed.length < 2) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            executeUniversalSearch(trimmed)
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = "",
                searchLoading = false,
                searchError = null,
                searchMatchingApps = emptyList(),
                searchIncludedResults = emptyList(),
                searchOtherResults = emptyList()
            )
        }
    }

    private suspend fun executeUniversalSearch(query: String) {
        val prefs = _uiState.value.prefs
        _uiState.update { it.copy(searchLoading = true, searchError = null) }
        val result = tmdbRepo.searchUniversal(
            mode = prefs.tmdbMode,
            apiKey = prefs.tmdbApiKey,
            proxyUrl = prefs.tmdbProxyUrl,
            region = prefs.region,
            language = prefs.language,
            query = query,
            installedApps = _uiState.value.allApps
        )
        _uiState.update {
            it.copy(
                searchLoading = false,
                searchIncludedResults = result.includedInInstalledApps,
                searchOtherResults = result.otherMatches,
                searchError = result.errorMessage
            )
        }
    }

    fun switchToInput(inputId: String) {
        inputsRepo.switchToInput(inputId)
    }

    fun openSystemSettings() {
        val intent = Intent(Settings.ACTION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    fun openAppDetails(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { appContext.startActivity(intent) }
    }

    fun openAppMenu(app: AppItem) {
        _uiState.update { it.copy(selectedAppForMenu = app) }
    }

    fun dismissAppMenu() {
        _uiState.update { it.copy(selectedAppForMenu = null) }
    }

    fun openWatchNextMenu(item: NativeRecommendation) {
        _uiState.update { it.copy(selectedWatchNextForMenu = item) }
    }

    fun dismissWatchNextMenu() {
        _uiState.update { it.copy(selectedWatchNextForMenu = null) }
    }

    fun dismissWatchNextItem(item: NativeRecommendation) {
        val key = item.episodeDismissKey
        dismissWatchNextMenu()
        if (key != null) {
            viewModelScope.launch {
                prefsRepo.dismissWatchNextKey(key)
            }
        }
    }

    fun openTmdbDetail(item: TmdbRecommendation) {
        _uiState.update { it.copy(selectedTmdbItem = item) }
    }

    fun dismissTmdbDetail() {
        _uiState.update { it.copy(selectedTmdbItem = null) }
    }

    fun toggleShowHiddenInAppsTab() {
        _uiState.update { it.copy(showHiddenInAppsTab = !it.showHiddenInAppsTab) }
    }

    fun toggleEditMode() {
        _uiState.update {
            val next = !it.isEditMode
            it.copy(
                isEditMode = next,
                reorderingPackage = if (!next) null else it.reorderingPackage
            )
        }
    }

    fun exitEditMode() {
        _uiState.update { it.copy(isEditMode = false, reorderingPackage = null) }
    }

    fun startReordering(packageName: String) {
        _uiState.update {
            it.copy(
                selectedAppForMenu = null,
                isEditMode = true,
                reorderingPackage = packageName
            )
        }
    }

    fun finishReordering() {
        _uiState.update { it.copy(reorderingPackage = null) }
    }

    fun moveApp(packageName: String, delta: Int) {
        val currentOrder = if (_uiState.value.activeTab == LauncherTab.APPS && _uiState.value.showHiddenInAppsTab) {
            _uiState.value.allApps.map { it.packageName }
        } else {
            _uiState.value.visibleApps.map { it.packageName }
        }
        viewModelScope.launch {
            prefsRepo.moveApp(packageName, delta, currentOrder)
        }
    }

    fun moveAppToFront(packageName: String) {
        val currentOrder = _uiState.value.allApps.map { it.packageName }
        viewModelScope.launch {
            prefsRepo.moveAppToFront(packageName, currentOrder)
            dismissAppMenu()
        }
    }

    fun setAppHidden(packageName: String, hide: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAppHidden(packageName, hide)
            dismissAppMenu()
        }
    }

    fun updateTmdbApiKey(apiKey: String) {
        viewModelScope.launch { prefsRepo.updateTmdbApiKey(apiKey) }
    }

    fun updateTmdbProxyUrl(proxyUrl: String) {
        viewModelScope.launch { prefsRepo.updateTmdbProxyUrl(proxyUrl) }
    }

    fun saveTmdbDirect(newApiKey: String) {
        viewModelScope.launch {
            val trimmed = newApiKey.trim()
            if (trimmed.isNotEmpty()) {
                prefsRepo.updateTmdbApiKey(trimmed)
            }
            prefsRepo.updateTmdbMode(TmdbConnectionMode.DIRECT)
            dismissTmdbConfigDialog()
        }
    }

    fun saveTmdbProxy(proxyUrl: String) {
        viewModelScope.launch {
            val validated = TmdbEndpointValidator.validateProxyUrl(proxyUrl)
            if (validated is ProxyValidationResult.Valid) {
                prefsRepo.updateTmdbProxyUrl(validated.normalizedUrl)
                prefsRepo.updateTmdbMode(TmdbConnectionMode.PROXY)
                dismissTmdbConfigDialog()
            }
        }
    }

    fun clearCustomTmdbCredentials() {
        viewModelScope.launch {
            prefsRepo.clearCustomTmdbCredentials()
            dismissTmdbConfigDialog()
        }
    }

    fun openTmdbConfigDialog() {
        _uiState.update { it.copy(showTmdbConfigDialog = true) }
    }

    fun dismissTmdbConfigDialog() {
        _uiState.update { it.copy(showTmdbConfigDialog = false) }
    }

    fun updateRegion(region: String) {
        viewModelScope.launch { prefsRepo.updateRegion(region) }
    }

    fun updateLanguage(language: String) {
        viewModelScope.launch { prefsRepo.updateLanguage(language) }
    }

    fun setShowNativeRows(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setShowNativeRows(enabled) }
    }

    fun setShowTmdbRows(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setShowTmdbRows(enabled) }
    }

    fun setReducedMotion(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setReducedMotion(enabled) }
    }

    fun setNightModeLevel(level: NightModeLevel) {
        if (level != NightModeLevel.OFF && !Settings.canDrawOverlays(appContext)) {
            openOverlayPermissionSettings()
            return
        }
        viewModelScope.launch {
            prefsRepo.setNightModeLevel(level)
            NightModeOverlayService.apply(appContext, level)
        }
    }

    fun toggleOverlay() {
        val canOverlay = Settings.canDrawOverlays(appContext)
        if (!canOverlay) {
            openOverlayPermissionSettings()
            return
        }
        val next = !_uiState.value.prefs.overlayEnabled
        viewModelScope.launch {
            prefsRepo.setOverlayEnabled(next)
            if (next) {
                SystemStatsOverlayService.start(appContext, _uiState.value.prefs.overlayCorner)
            } else {
                SystemStatsOverlayService.stop(appContext)
            }
        }
    }

    fun selectOverlayCorner(corner: OverlayCorner) {
        viewModelScope.launch {
            prefsRepo.setOverlayCorner(corner)
            if (_uiState.value.prefs.overlayEnabled && Settings.canDrawOverlays(appContext)) {
                SystemStatsOverlayService.start(appContext, corner)
            }
        }
    }

    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching {
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) {
            openSystemSettings()
        }
    }

    fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${appContext.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching {
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) {
            openSystemSettings()
        }
    }
}
