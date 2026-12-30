package com.minimaltv.launcher.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.minimaltv.launcher.data.model.AppItem
import com.minimaltv.launcher.data.model.TmdbRecommendation
import com.minimaltv.launcher.ui.LauncherUiState
import com.minimaltv.launcher.ui.components.AppTileCard
import com.minimaltv.launcher.ui.components.SectionHeader
import com.minimaltv.launcher.ui.components.TmdbPosterCard
import com.minimaltv.launcher.ui.components.TvFocusRow
import com.minimaltv.launcher.ui.theme.LocalReducedMotion
import com.minimaltv.launcher.ui.theme.MinimalColors
import com.minimaltv.launcher.ui.theme.resolveReducedMotionFocusScale

private val QUICK_SEARCH_CHIPS = listOf(
    "Anime",
    "Acción",
    "Ciencia ficción",
    "Comedia",
    "Terror",
    "Documental",
    "Suspenso"
)

/**
 * Pantalla de Búsqueda Universal (apps instaladas + películas/series incluidas en tus suscripciones).
 * Inspirada en el flujo de búsqueda directa para D-Pad de tvhome, manteniendo el IME nativo de
 * Android TV y presupuesto mínimo de RAM (sin teclados personalizados pesados).
 */
@Composable
fun SearchScreen(
    state: LauncherUiState,
    voiceAvailable: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onClearSearch: () -> Unit,
    onRequestVoiceSearch: () -> Unit,
    onLaunchApp: (AppItem) -> Unit,
    onOpenAppMenu: (AppItem) -> Unit,
    onOpenTmdbItem: (TmdbRecommendation) -> Unit
) {
    val searchFieldFocus = remember { FocusRequester() }
    var fieldFocused by remember { mutableStateOf(false) }
    val reducedMotion = LocalReducedMotion.current

    LaunchedEffect(Unit) {
        runCatching { searchFieldFocus.requestFocus() }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "search_bar") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 40.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Búsqueda universal",
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = "Busca apps instaladas, películas, series o anime en tus suscripciones (0 % PPV).",
                    style = MaterialTheme.typography.bodyMedium
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (voiceAvailable) {
                        SearchIconButton(
                            label = "Voz",
                            icon = Icons.Rounded.Mic,
                            highlighted = true,
                            onClick = onRequestVoiceSearch
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MinimalColors.Surface)
                            .padding(horizontal = 16.dp, vertical = 13.dp)
                            .onFocusChanged { fieldFocused = it.hasFocus }
                    ) {
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = "Escribe un título, género o app (ej. Naruto, Dune, Netflix)...",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    color = if (fieldFocused) MinimalColors.TextSecondary else MinimalColors.TextMuted
                                )
                            )
                        }
                        BasicTextField(
                            value = state.searchQuery,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            cursorBrush = SolidColor(MinimalColors.Accent),
                            textStyle = TextStyle(
                                color = MinimalColors.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { onSubmitSearch(state.searchQuery) }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFieldFocus)
                        )
                    }

                    SearchIconButton(
                        label = "Buscar",
                        icon = Icons.Rounded.Search,
                        highlighted = true,
                        onClick = { onSubmitSearch(state.searchQuery) }
                    )

                    if (state.searchQuery.isNotBlank()) {
                        SearchIconButton(
                            label = "Limpiar",
                            icon = Icons.Rounded.Clear,
                            highlighted = false,
                            onClick = onClearSearch
                        )
                    }
                }

                // Sugerencias rápidas navegables con 1 clic en el D-Pad
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(QUICK_SEARCH_CHIPS, key = { it }) { chip ->
                        Surface(
                            onClick = { onSubmitSearch(chip) },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = MinimalColors.SurfaceElevated,
                                focusedContainerColor = MinimalColors.Accent,
                                contentColor = MinimalColors.TextSecondary,
                                focusedContentColor = Color.White
                            ),
                            scale = ClickableSurfaceDefaults.scale(
                                focusedScale = resolveReducedMotionFocusScale(reducedMotion, 1.05f)
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(
                                    border = BorderStroke(1.dp, MinimalColors.BorderIdle),
                                    shape = RoundedCornerShape(999.dp)
                                ),
                                focusedBorder = Border(
                                    border = BorderStroke(2.dp, Color.White),
                                    shape = RoundedCornerShape(999.dp)
                                )
                            )
                        ) {
                            Text(
                                text = chip,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        if (state.searchLoading) {
            item(key = "search_loading") {
                Text(
                    text = "Buscando en tus aplicaciones y catálogo en español...",
                    style = MaterialTheme.typography.titleMedium.copy(color = MinimalColors.Accent),
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
            }
        }

        if (!state.searchError.isNullOrBlank()) {
            item(key = "search_error") {
                Text(
                    text = state.searchError,
                    style = MaterialTheme.typography.bodyLarge.copy(color = MinimalColors.Danger),
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
            }
        }

        // 1. Aplicaciones instaladas que coinciden con la búsqueda
        if (state.searchMatchingApps.isNotEmpty()) {
            item(key = "search_apps_row") {
                Column {
                    SectionHeader(
                        title = "Aplicaciones instaladas",
                        badge = "${state.searchMatchingApps.size}"
                    )
                    TvFocusRow(
                        contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp)
                    ) { firstFocusModifier ->
                        itemsIndexed(state.searchMatchingApps, key = { _, it -> "sa_${it.packageName}" }) { idx, app ->
                            AppTileCard(
                                app = app,
                                isEditMode = false,
                                onClick = { onLaunchApp(app) },
                                onOpenMenu = { onOpenAppMenu(app) },
                                modifier = if (idx == 0) firstFocusModifier else Modifier
                            )
                        }
                    }
                }
            }
        }

        // 2. Títulos disponibles directamente en las suscripciones instaladas (0 % PPV)
        if (state.searchIncludedResults.isNotEmpty()) {
            item(key = "search_included_row") {
                Column {
                    SectionHeader(
                        title = "Incluido en tus apps instaladas",
                        badge = "Sin pagos extra · ${state.prefs.region}"
                    )
                    TvFocusRow(
                        contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp)
                    ) { firstFocusModifier ->
                        itemsIndexed(
                            items = state.searchIncludedResults,
                            key = { _, it -> "si_${it.mediaType.name}_${it.id}" }
                        ) { idx, item ->
                            TmdbPosterCard(
                                item = item,
                                showProviderBadge = true,
                                onClick = { onOpenTmdbItem(item) },
                                modifier = if (idx == 0) firstFocusModifier else Modifier
                            )
                        }
                    }
                }
            }
        }

        // 3. Otros resultados en español (permite ver sinopsis y tráiler en YouTube)
        if (state.searchOtherResults.isNotEmpty()) {
            item(key = "search_other_row") {
                Column {
                    SectionHeader(
                        title = "Otros títulos encontrados",
                        badge = "Ver ficha o tráiler"
                    )
                    TvFocusRow(
                        contentPadding = PaddingValues(horizontal = 40.dp, vertical = 8.dp)
                    ) { firstFocusModifier ->
                        itemsIndexed(
                            items = state.searchOtherResults,
                            key = { _, it -> "so_${it.mediaType.name}_${it.id}" }
                        ) { idx, item ->
                            TmdbPosterCard(
                                item = item,
                                showProviderBadge = false,
                                onClick = { onOpenTmdbItem(item) },
                                modifier = if (idx == 0) firstFocusModifier else Modifier
                            )
                        }
                    }
                }
            }
        }

        if (!state.searchLoading &&
            state.searchQuery.trim().length >= 2 &&
            state.searchMatchingApps.isEmpty() &&
            state.searchIncludedResults.isEmpty() &&
            state.searchOtherResults.isEmpty() &&
            state.searchError.isNullOrBlank()
        ) {
            item(key = "search_empty") {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Sin resultados para \"${state.searchQuery.trim()}\". Prueba con otro título o género.",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
            }
        }
    }
}

@Composable
private fun SearchIconButton(
    label: String,
    icon: ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (highlighted) MinimalColors.SurfaceElevated else MinimalColors.Surface,
            focusedContainerColor = MinimalColors.Accent,
            contentColor = MinimalColors.TextPrimary,
            focusedContentColor = Color.White
        ),
        scale = ClickableSurfaceDefaults.scale(
            focusedScale = resolveReducedMotionFocusScale(reducedMotion, 1.05f)
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, MinimalColors.BorderIdle),
                shape = RoundedCornerShape(12.dp)
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
                shape = RoundedCornerShape(12.dp)
            )
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
            )
        }
    }
}
