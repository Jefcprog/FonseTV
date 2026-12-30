package com.minimaltv.launcher.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.minimaltv.launcher.data.model.AppItem
import com.minimaltv.launcher.data.model.NativeRecommendation
import com.minimaltv.launcher.data.model.TmdbRecommendation
import com.minimaltv.launcher.ui.LauncherUiState
import com.minimaltv.launcher.ui.hasPendingHomeReset
import com.minimaltv.launcher.ui.shouldApplyInitialHomeFocus
import com.minimaltv.launcher.ui.components.AppTileCard
import com.minimaltv.launcher.ui.components.HeroBackdropBanner
import com.minimaltv.launcher.ui.components.HeroSpotlight
import com.minimaltv.launcher.ui.components.NativeMediaCard
import com.minimaltv.launcher.ui.components.SectionHeader
import com.minimaltv.launcher.ui.components.TmdbPosterCard
import com.minimaltv.launcher.ui.components.TvFocusRow
import com.minimaltv.launcher.ui.theme.LocalReducedMotion
import com.minimaltv.launcher.ui.theme.MinimalColors
import java.util.Locale

@Composable
fun HomeScreen(
    state: LauncherUiState,
    pendingScrollToTopNonce: Int = 0,
    onScrollToTopHandled: (Int) -> Unit = {},
    onFocusTopNav: () -> Unit = {},
    onHomeResetHandled: (Int) -> Unit = {},
    onInitialHomeFocusApplied: () -> Unit = {},
    onLaunchApp: (AppItem) -> Unit,
    onOpenAppMenu: (AppItem) -> Unit,
    onToggleEditMode: () -> Unit,
    onMoveApp: (AppItem, Int) -> Unit,
    onFinishReorder: () -> Unit,
    onMediaPrevious: () -> Unit,
    onMediaPlayPause: () -> Unit,
    onMediaNext: () -> Unit,
    onOpenNowPlayingApp: () -> Unit,
    onOpenNativeItem: (NativeRecommendation) -> Unit,
    onOpenTmdbItem: (TmdbRecommendation) -> Unit,
    onOpenSettings: () -> Unit,
    onRequestTvPermission: () -> Unit
) {
    val listState = rememberLazyListState()
    val firstAppFocus = remember { FocusRequester() }
    var firstAppHasFocus by remember { mutableStateOf(false) }
    val reducedMotion = LocalReducedMotion.current

    LaunchedEffect(state.homeApps.isEmpty()) {
        if (state.homeApps.isEmpty()) {
            firstAppHasFocus = false
        }
    }

    LaunchedEffect(state.homeApps.isNotEmpty(), state.initialHomeFocusApplied) {
        if (shouldApplyInitialHomeFocus(state)) {
            withFrameNanos { }
            runCatching { firstAppFocus.requestFocus() }
            onInitialHomeFocusApplied()
        }
    }

    LaunchedEffect(state.homeResetNonce, state.handledHomeResetNonce) {
        if (hasPendingHomeReset(state)) {
            val nonceToHandle = state.homeResetNonce
            listState.scrollToItem(0)
            withFrameNanos { }
            if (state.homeApps.isNotEmpty()) {
                runCatching { firstAppFocus.requestFocus() }
                withFrameNanos { }
            }
            if (state.homeApps.isEmpty() || !firstAppHasFocus) {
                onFocusTopNav()
            }
            onHomeResetHandled(nonceToHandle)
        }
    }

    LaunchedEffect(pendingScrollToTopNonce) {
        if (pendingScrollToTopNonce > 0) {
            if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                if (reducedMotion) {
                    listState.scrollToItem(0)
                } else {
                    listState.animateScrollToItem(0)
                }
            }
            onScrollToTopHandled(pendingScrollToTopNonce)
        }
    }

    val defaultSpotlight = remember(state.watchNext, state.perAppRecommendations) {
        val firstWn = state.watchNext.firstOrNull()
        val firstTmdb = state.perAppRecommendations.firstOrNull()?.let { row ->
            row.items.firstOrNull()?.let { item -> row.appName to item }
        }
        when {
            firstTmdb != null -> firstTmdb.second.toHeroSpotlight(firstTmdb.first)
            firstWn != null -> firstWn.toHeroSpotlight()
            else -> null
        }
    }
    var focusedSpotlight by remember { mutableStateOf<HeroSpotlight?>(null) }
    val activeSpotlight = focusedSpotlight ?: defaultSpotlight

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // 0. Hero cinematográfico con backdrop RGB_565 (~450 KB) actualizado por la tarjeta enfocada
        if (activeSpotlight != null) {
            item(key = "hero_backdrop") {
                HeroBackdropBanner(
                    spotlight = activeSpotlight,
                    reducedMotion = reducedMotion
                )
            }
        }

        // 1. Fila principal: Mis aplicaciones (foco inmediato al encender la TV)
        item(key = "apps_row") {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 40.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Mis aplicaciones",
                            style = MaterialTheme.typography.titleLarge
                        )
                        if (state.reorderingPackage != null) {
                            Text(
                                text = "Usa ◀ ▶ para ordenar la app · Pulsa OK al terminar",
                                style = MaterialTheme.typography.labelMedium.copy(color = MinimalColors.Accent)
                            )
                        } else if (state.isEditMode) {
                            Text(
                                text = "Pulsa OK en cualquier app para ordenar u ocultar",
                                style = MaterialTheme.typography.labelMedium.copy(color = MinimalColors.TextSecondary)
                            )
                        }
                    }

                    Surface(
                        onClick = onToggleEditMode,
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (state.isEditMode) MinimalColors.Accent.copy(alpha = 0.25f) else MinimalColors.Surface,
                            focusedContainerColor = MinimalColors.Accent,
                            contentColor = if (state.isEditMode) Color.White else MinimalColors.TextSecondary,
                            focusedContentColor = Color.White
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(
                                    1.dp,
                                    if (state.isEditMode) MinimalColors.Accent else MinimalColors.BorderIdle
                                ),
                                shape = RoundedCornerShape(999.dp)
                            ),
                            focusedBorder = Border(
                                border = BorderStroke(2.dp, Color.White),
                                shape = RoundedCornerShape(999.dp)
                            )
                        )
                    ) {
                        Text(
                            text = if (state.isEditMode) "Listo" else "Organizar",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
                TvFocusRow { rowFirstFocus ->
                    itemsIndexed(
                        items = state.homeApps,
                        key = { _, app -> app.packageName }
                    ) { index, app ->
                        AppTileCard(
                            app = app,
                            isEditMode = state.isEditMode,
                            isBeingReordered = state.reorderingPackage == app.packageName,
                            onClick = { onLaunchApp(app) },
                            onOpenMenu = { onOpenAppMenu(app) },
                            onMoveLeft = { onMoveApp(app, -1) },
                            onMoveRight = { onMoveApp(app, 1) },
                            onFinishReorder = onFinishReorder,
                            modifier = if (index == 0) {
                                Modifier
                                    .onFocusChanged { firstAppHasFocus = it.hasFocus }
                                    .let {
                                        if (state.reorderingPackage == null) {
                                            it
                                                .focusRequester(firstAppFocus)
                                                .focusRequester(rowFirstFocus)
                                        } else {
                                            it
                                        }
                                    }
                            } else {
                                Modifier
                            }
                        )
                    }
                }
            }
        }

        // 2. Aviso discreto solo si aún falta el permiso de "Seguir viendo"
        if (state.prefs.showNativeRows && !state.hasTvListingsPermission) {
            item(key = "setup_hints") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    HintCard(
                        title = "Activar \"Seguir viendo\"",
                        subtitle = "Concede el permiso para continuar lo que estás viendo en cada aplicación.",
                        actionLabel = "Conceder permiso",
                        onClick = onRequestTvPermission,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. Fila "Seguir viendo" (solo en progreso, sin Watchlist ni pagos extra)
        if (state.watchNext.isNotEmpty()) {
            item(key = "watch_next_row") {
                Column {
                    SectionHeader(
                        title = "Seguir viendo",
                        badge = "En progreso"
                    )
                    TvFocusRow { rowFirstFocus ->
                        itemsIndexed(
                            items = state.watchNext,
                            key = { _, it -> "wn_${it.packageName}_${it.id}" }
                        ) { index, item ->
                            NativeMediaCard(
                                item = item,
                                onClick = { onOpenNativeItem(item) },
                                onFocused = { focusedSpotlight = item.toHeroSpotlight() },
                                modifier = if (index == 0) Modifier.focusRequester(rowFirstFocus) else Modifier
                            )
                        }
                    }
                }
            }
        }

        // 4. Filas de recomendaciones separadas por CADA app de streaming instalada (solo suscripción, 0 % PPV)
        if (state.prefs.showTmdbRows && state.perAppRecommendations.isNotEmpty()) {
            items(
                items = state.perAppRecommendations,
                key = { "app_rec_${it.packageName}" }
            ) { row ->
                Column {
                    SectionHeader(
                        title = "Recomendado en ${row.appName}",
                        badge = "Incluido en tu suscripción · ${state.prefs.region}"
                    )
                    TvFocusRow { rowFirstFocus ->
                        itemsIndexed(
                            items = row.items,
                            key = { _, it -> "${row.packageName}_${it.mediaType.name}_${it.id}" }
                        ) { index, item ->
                            TmdbPosterCard(
                                item = item,
                                onClick = { onOpenTmdbItem(item) },
                                onFocused = { focusedSpotlight = item.toHeroSpotlight(row.appName) },
                                modifier = if (index == 0) Modifier.focusRequester(rowFirstFocus) else Modifier
                            )
                        }
                    }
                }
            }
        }

        // Error discreto de TMDB si ocurrió alguno
        if (state.prefs.showTmdbRows && !state.tmdbError.isNullOrBlank()) {
            item(key = "tmdb_error") {
                Text(
                    text = state.tmdbError,
                    style = MaterialTheme.typography.bodyMedium.copy(color = MinimalColors.Danger),
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
            }
        }
    }
}

@Composable
private fun HintCard(
    title: String,
    subtitle: String,
    actionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MinimalColors.Surface,
            focusedContainerColor = MinimalColors.SurfaceElevated
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, MinimalColors.BorderIdle),
                shape = RoundedCornerShape(14.dp)
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, MinimalColors.Accent),
                shape = RoundedCornerShape(14.dp)
            )
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium.copy(color = MinimalColors.Accent),
                modifier = Modifier.padding(start = 16.dp)
            )
        }
    }
}

private fun NativeRecommendation.toHeroSpotlight(): HeroSpotlight {
    return HeroSpotlight(
        idKey = "wn_${packageName}_$id",
        title = title,
        subtitle = subtitle ?: "Continuar viendo",
        overview = "Retoma exactamente donde lo dejaste en $appName.",
        badge = "Seguir viendo · $appName",
        imageUrl = posterUrl
    )
}

private fun TmdbRecommendation.toHeroSpotlight(appName: String): HeroSpotlight {
    val rating = if (voteAverage > 0.0) " · ★ ${String.format(Locale.US, "%.1f", voteAverage)}" else ""
    val meta = listOfNotNull(
        releaseYear.takeIf { it.isNotBlank() },
        mediaType.labelEs
    ).joinToString(" · ") + rating
    return HeroSpotlight(
        idKey = "tmdb_${mediaType.name}_$id",
        title = title,
        subtitle = meta,
        overview = overview,
        badge = appName,
        imageUrl = backdropUrl ?: posterUrl
    )
}
