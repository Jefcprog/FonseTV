package com.minimaltv.launcher

import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import com.minimaltv.launcher.data.tvprovider.TvProviderRepository
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.minimaltv.launcher.ui.LauncherTab
import com.minimaltv.launcher.ui.LauncherViewModel
import com.minimaltv.launcher.ui.components.TopNavBar
import com.minimaltv.launcher.ui.screens.AllAppsScreen
import com.minimaltv.launcher.ui.screens.AppOptionsDialog
import com.minimaltv.launcher.ui.screens.HomeScreen
import com.minimaltv.launcher.ui.screens.InputsScreen
import com.minimaltv.launcher.ui.screens.SearchScreen
import com.minimaltv.launcher.ui.screens.SettingsScreen
import com.minimaltv.launcher.ui.screens.TmdbConfigDialog
import com.minimaltv.launcher.ui.screens.TmdbDetailDialog
import com.minimaltv.launcher.ui.screens.WatchNextOptionsDialog
import com.minimaltv.launcher.ui.theme.LocalReducedMotion
import com.minimaltv.launcher.ui.theme.MinimalColors
import com.minimaltv.launcher.ui.theme.MinimalTvTheme

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()

    private val tvListingsPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshAll(forceTmdb = false)
    }

    private val voiceSearchLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
        if (!spoken.isNullOrBlank()) {
            viewModel.selectTab(LauncherTab.SEARCH)
            viewModel.submitUniversalSearch(spoken)
        }
    }

    private fun isVoiceSearchAvailable(): Boolean {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        return intent.resolveActivity(packageManager) != null
    }

    private fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Busca una película, serie o aplicación")
        }
        runCatching { voiceSearchLauncher.launch(intent) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent, isNewIntent = false)

        val voiceAvailable = isVoiceSearchAvailable()
        setContent {
            val state by viewModel.uiState.collectAsState()
            MinimalTvTheme(forceReducedMotion = state.prefs.reducedMotion) {
                MinimalTvRoot(
                    viewModel = viewModel,
                    voiceAvailable = voiceAvailable,
                    onRequestVoiceSearch = ::startVoiceSearch,
                    onRequestTvPermission = {
                        tvListingsPermissionLauncher.launch(TvProviderRepository.PERMISSION_READ_TV_LISTINGS)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent, isNewIntent = true)
    }

    private fun handleIncomingIntent(intent: Intent?, isNewIntent: Boolean) {
        when (
            val resolved = resolveIncomingIntentAction(
                action = intent?.action,
                categories = intent?.categories,
                openTabExtra = intent?.getStringExtra(EXTRA_OPEN_TAB),
                isNewIntent = isNewIntent
            )
        ) {
            is IncomingIntentAction.OpenTab -> viewModel.selectTab(resolved.tab)
            IncomingIntentAction.ReturnToHome -> viewModel.returnToHome()
            IncomingIntentAction.Ignore -> Unit
        }
    }

    override fun onResume() {
        super.onResume()
        // Al volver al launcher desde una app de streaming, actualiza "Seguir viendo", stats y apps
        viewModel.refreshSystemStats()
        viewModel.refreshAll(forceTmdb = false)
    }

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
    }
}

internal sealed class IncomingIntentAction {
    data class OpenTab(val tab: LauncherTab) : IncomingIntentAction()
    data object ReturnToHome : IncomingIntentAction()
    data object Ignore : IncomingIntentAction()
}

internal fun resolveIncomingIntentAction(
    action: String?,
    categories: Set<String>?,
    openTabExtra: String?,
    isNewIntent: Boolean
): IncomingIntentAction {
    if (openTabExtra != null) {
        val tab = runCatching { LauncherTab.valueOf(openTabExtra) }.getOrNull()
        return if (tab != null) IncomingIntentAction.OpenTab(tab) else IncomingIntentAction.Ignore
    }
    val isHomeIntent = action == Intent.ACTION_MAIN &&
        categories?.contains(Intent.CATEGORY_HOME) == true
    return if (isNewIntent && isHomeIntent) {
        IncomingIntentAction.ReturnToHome
    } else {
        IncomingIntentAction.Ignore
    }
}

internal data class HomeTopBarScrollState(
    val homeContentHadFocus: Boolean = false,
    val scrollToTopNonce: Int = 0,
    val handledScrollToTopNonce: Int = 0
) {
    val hasPendingScrollToTop: Boolean
        get() = scrollToTopNonce > handledScrollToTopNonce

    fun onContentFocusGained(contentTab: LauncherTab, activeTab: LauncherTab): HomeTopBarScrollState =
        if (contentTab == LauncherTab.HOME && activeTab == LauncherTab.HOME) {
            copy(homeContentHadFocus = true)
        } else {
            this
        }

    fun onTopBarFocusGained(activeTab: LauncherTab): HomeTopBarScrollState =
        if (activeTab == LauncherTab.HOME && homeContentHadFocus) {
            copy(
                homeContentHadFocus = false,
                scrollToTopNonce = scrollToTopNonce + 1
            )
        } else {
            this
        }

    fun onScrollToTopHandled(handledNonce: Int): HomeTopBarScrollState =
        if (handledNonce > handledScrollToTopNonce) {
            copy(handledScrollToTopNonce = handledNonce)
        } else {
            this
        }

    fun onActiveTabChanged(activeTab: LauncherTab): HomeTopBarScrollState =
        if (activeTab != LauncherTab.HOME) {
            copy(
                homeContentHadFocus = false,
                handledScrollToTopNonce = scrollToTopNonce
            )
        } else {
            this
        }
}

@Composable
private fun MinimalTvRoot(
    viewModel: LauncherViewModel,
    voiceAvailable: Boolean,
    onRequestVoiceSearch: () -> Unit,
    onRequestTvPermission: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    // Como Launcher principal, el botón Atrás cierra diálogos, sale de Organizar o vuelve a Inicio
    BackHandler(enabled = true) {
        when {
            state.showTmdbConfigDialog -> viewModel.dismissTmdbConfigDialog()
            state.selectedTmdbItem != null -> viewModel.dismissTmdbDetail()
            state.selectedWatchNextForMenu != null -> viewModel.dismissWatchNextMenu()
            state.selectedAppForMenu != null -> viewModel.dismissAppMenu()
            state.reorderingPackage != null -> viewModel.finishReordering()
            state.isEditMode -> viewModel.exitEditMode()
            state.activeTab != LauncherTab.HOME -> viewModel.selectTab(LauncherTab.HOME)
        }
    }

    val topNavHomeFocus = remember { FocusRequester() }
    var homeScrollState by remember { mutableStateOf(HomeTopBarScrollState()) }

    LaunchedEffect(state.activeTab) {
        homeScrollState = homeScrollState.onActiveTabChanged(state.activeTab)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MinimalColors.Background)
    ) {
        TopNavBar(
            activeTab = state.activeTab,
            onSelectTab = viewModel::selectTab,
            onOpenSystemSettings = viewModel::openSystemSettings,
            homeTabFocusRequester = topNavHomeFocus,
            onBarFocusGained = {
                homeScrollState = homeScrollState.onTopBarFocusGained(state.activeTab)
            }
        )

        val reducedMotion = LocalReducedMotion.current
        AnimatedContent(
            targetState = state.activeTab,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    fadeIn(tween(150)) togetherWith fadeOut(tween(100))
                }
            },
            label = "launcher_tab_transition",
            modifier = Modifier.weight(1f)
        ) { currentTab ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { focusState ->
                        if (focusState.hasFocus) {
                            homeScrollState = homeScrollState.onContentFocusGained(
                                contentTab = currentTab,
                                activeTab = state.activeTab
                            )
                        }
                    }
            ) {
                when (currentTab) {
                    LauncherTab.HOME -> HomeScreen(
                        state = state,
                        pendingScrollToTopNonce = if (homeScrollState.hasPendingScrollToTop) {
                            homeScrollState.scrollToTopNonce
                        } else {
                            0
                        },
                        onScrollToTopHandled = { nonce ->
                            homeScrollState = homeScrollState.onScrollToTopHandled(nonce)
                        },
                        onFocusTopNav = { runCatching { topNavHomeFocus.requestFocus() } },
                        onHomeResetHandled = viewModel::markHomeResetHandled,
                        onInitialHomeFocusApplied = viewModel::markInitialHomeFocusApplied,
                        onLaunchApp = { viewModel.launchApp(it.packageName) },
                        onOpenAppMenu = viewModel::openAppMenu,
                        onToggleEditMode = viewModel::toggleEditMode,
                        onMoveApp = { app, delta -> viewModel.moveApp(app.packageName, delta) },
                        onFinishReorder = viewModel::finishReordering,
                        onMediaPrevious = viewModel::skipMediaPrevious,
                        onMediaPlayPause = viewModel::toggleMediaPlayPause,
                        onMediaNext = viewModel::skipMediaNext,
                        onOpenNowPlayingApp = viewModel::openNowPlayingApp,
                        onOpenNativeItem = viewModel::openNativeRecommendation,
                        onOpenWatchNextMenu = viewModel::openWatchNextMenu,
                        onOpenTmdbItem = viewModel::openTmdbDetail,
                        onOpenSettings = { viewModel.selectTab(LauncherTab.SETTINGS) },
                        onRequestTvPermission = onRequestTvPermission
                    )

                    LauncherTab.SEARCH -> SearchScreen(
                        state = state,
                        voiceAvailable = voiceAvailable,
                        onQueryChange = viewModel::updateSearchQuery,
                        onSubmitSearch = viewModel::submitUniversalSearch,
                        onClearSearch = viewModel::clearSearch,
                        onRequestVoiceSearch = onRequestVoiceSearch,
                        onLaunchApp = { viewModel.launchApp(it.packageName) },
                        onOpenAppMenu = viewModel::openAppMenu,
                        onOpenTmdbItem = viewModel::openTmdbDetail
                    )

                    LauncherTab.APPS -> AllAppsScreen(
                        state = state,
                        onLaunchApp = { viewModel.launchApp(it.packageName) },
                        onOpenAppMenu = viewModel::openAppMenu,
                        onToggleEditMode = viewModel::toggleEditMode,
                        onMoveApp = { app, delta -> viewModel.moveApp(app.packageName, delta) },
                        onFinishReorder = viewModel::finishReordering,
                        onToggleShowHidden = viewModel::toggleShowHiddenInAppsTab
                    )

                    LauncherTab.INPUTS -> InputsScreen(
                        inputs = state.tvInputs,
                        onSelectInput = { viewModel.switchToInput(it.id) },
                        onOpenSystemSettings = viewModel::openSystemSettings
                    )

                    LauncherTab.SETTINGS -> SettingsScreen(
                        state = state,
                        onRequestTvPermission = onRequestTvPermission,
                        onToggleNativeRows = viewModel::setShowNativeRows,
                        onToggleTmdbRows = viewModel::setShowTmdbRows,
                        onToggleReducedMotion = viewModel::setReducedMotion,
                        onSelectNightMode = viewModel::setNightModeLevel,
                        onRefreshNow = { viewModel.refreshAll(forceTmdb = true) },
                        onToggleOverlay = viewModel::toggleOverlay,
                        onSelectOverlayCorner = viewModel::selectOverlayCorner,
                        onOpenOverlayPermission = viewModel::openOverlayPermissionSettings,
                        onOpenAccessibilityPermission = viewModel::openAccessibilitySettings,
                        onOpenTmdbConfig = viewModel::openTmdbConfigDialog
                    )
                }
            }
        }
    }

    if (state.showTmdbConfigDialog) {
        TmdbConfigDialog(
            currentMode = state.prefs.tmdbMode,
            currentProxyUrl = state.prefs.tmdbProxyUrl,
            hasCustomKey = state.prefs.hasCustomTmdbKey,
            hasAnySource = state.prefs.hasTmdbSource,
            onSaveDirect = viewModel::saveTmdbDirect,
            onSaveProxy = viewModel::saveTmdbProxy,
            onClear = viewModel::clearCustomTmdbCredentials,
            onDismiss = viewModel::dismissTmdbConfigDialog
        )
    }

    state.selectedAppForMenu?.let { app ->
        AppOptionsDialog(
            app = app,
            onDismiss = viewModel::dismissAppMenu,
            onOpen = { viewModel.launchApp(app.packageName) },
            onStartReorder = { viewModel.startReordering(app.packageName) },
            onMoveToFront = { viewModel.moveAppToFront(app.packageName) },
            onToggleHidden = { viewModel.setAppHidden(app.packageName, !app.isHidden) },
            onOpenAppInfo = { viewModel.openAppDetails(app.packageName) }
        )
    }

    state.selectedWatchNextForMenu?.let { wnItem ->
        WatchNextOptionsDialog(
            item = wnItem,
            onDismiss = viewModel::dismissWatchNextMenu,
            onOpen = { viewModel.openNativeRecommendation(wnItem) },
            onRemoveFromWatchNext = { viewModel.dismissWatchNextItem(wnItem) }
        )
    }

    state.selectedTmdbItem?.let { tmdbItem ->
        TmdbDetailDialog(
            item = tmdbItem,
            onDismiss = viewModel::dismissTmdbDetail,
            onOpenInProvider = { pkg -> viewModel.launchApp(pkg, tmdbItem.title) },
            onWatchTrailer = { viewModel.openTrailer(tmdbItem.title) }
        )
    }
}
