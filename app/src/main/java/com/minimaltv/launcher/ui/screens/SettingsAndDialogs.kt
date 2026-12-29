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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.minimaltv.launcher.data.model.AppItem
import com.minimaltv.launcher.data.model.NightModeLevel
import com.minimaltv.launcher.data.model.OverlayCorner
import com.minimaltv.launcher.data.model.RemapAction
import com.minimaltv.launcher.data.model.RemappableButton
import com.minimaltv.launcher.data.model.TmdbRecommendation
import com.minimaltv.launcher.data.system.SleepTimerManager
import com.minimaltv.launcher.data.system.SystemStatsProvider
import com.minimaltv.launcher.ui.LauncherUiState
import com.minimaltv.launcher.ui.theme.LocalReducedMotion
import com.minimaltv.launcher.ui.theme.MinimalColors
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SettingsScreen(
    state: LauncherUiState,
    onRequestTvPermission: () -> Unit,
    onToggleNativeRows: (Boolean) -> Unit,
    onToggleTmdbRows: (Boolean) -> Unit,
    onToggleReducedMotion: (Boolean) -> Unit,
    onSelectNightMode: (NightModeLevel) -> Unit,
    onSelectSleepTimer: (Int) -> Unit,
    onCycleButtonRemap: (RemappableButton) -> Unit,
    onRefreshNow: () -> Unit,
    onToggleOverlay: () -> Unit,
    onSelectOverlayCorner: (OverlayCorner) -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onOpenAccessibilityPermission: () -> Unit,
    onOpenTmdbConfig: () -> Unit
) {
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val scrollToTopOnFocus = Modifier.onFocusChanged { focusState ->
        if (focusState.hasFocus) {
            coroutineScope.launch { scrollState.animateScrollTo(0) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 40.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Monitor compacto de RAM, Almacenamiento y Red en 2 columnas (cabe completo sin recortarse)
        val stats = state.systemStats
        SettingsCard(title = "Almacenamiento, memoria RAM y red en tiempo real") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    StatMeterRow(
                        label = "Memoria RAM",
                        summary = "${SystemStatsProvider.formatSize(stats.ramUsedBytes)} / ${SystemStatsProvider.formatSize(stats.ramTotalBytes)} · Disp: ${SystemStatsProvider.formatSize(stats.ramAvailableBytes)} · Fonse TV: ${SystemStatsProvider.formatSize(stats.appRamBytes)}",
                        percent = stats.ramUsedPercent,
                        fillColor = MinimalColors.Accent,
                        modifier = Modifier.weight(1f)
                    )
                    StatMeterRow(
                        label = "Almacenamiento interno",
                        summary = "${SystemStatsProvider.formatSize(stats.storageUsedBytes)} / ${SystemStatsProvider.formatSize(stats.storageTotalBytes)} · Libre: ${SystemStatsProvider.formatSize(stats.storageFreeBytes)}",
                        percent = stats.storageUsedPercent,
                        fillColor = MinimalColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Red (${stats.networkLabel}) · Superposición con botón Menú (≡) · Música con botón T",
                        style = MaterialTheme.typography.bodyMedium.copy(color = MinimalColors.TextPrimary)
                    )
                    Text(
                        text = "↓ ${SystemStatsProvider.formatMbps(stats.downloadMbps)}   ↑ ${SystemStatsProvider.formatMbps(stats.uploadMbps)}",
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = MinimalColors.Accent,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = scrollToTopOnFocus
                ) {
                    item {
                        SettingsActionButton(
                            label = if (state.prefs.overlayEnabled && state.canDrawOverlays) {
                                "Superposición sobre apps: ACTIVA"
                            } else {
                                "Superposición sobre apps: INACTIVA"
                            },
                            highlighted = state.prefs.overlayEnabled && state.canDrawOverlays,
                            onClick = onToggleOverlay
                        )
                    }
                    if (!state.canDrawOverlays) {
                        item {
                            SettingsActionButton(
                                label = "Permitir superposición",
                                highlighted = false,
                                onClick = onOpenOverlayPermission
                            )
                        }
                    }
                    if (!state.isRemoteShortcutActive) {
                        item {
                            SettingsActionButton(
                                label = "Activar botón Menú (≡)",
                                highlighted = true,
                                onClick = onOpenAccessibilityPermission
                            )
                        }
                    }
                    items(OverlayCorner.entries) { corner ->
                        SettingsActionButton(
                            label = corner.labelEs,
                            highlighted = state.prefs.overlayCorner == corner,
                            onClick = { onSelectOverlayCorner(corner) }
                        )
                    }
                }
            }
        }

        // 2. Contenido en pantalla principal
        SettingsCard(title = "Contenido en pantalla principal") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    SettingsActionButton(
                        label = if (state.prefs.showNativeRows) "Seguir viendo: ACTIVO" else "Seguir viendo: DESACTIVADO",
                        highlighted = state.prefs.showNativeRows,
                        onClick = { onToggleNativeRows(!state.prefs.showNativeRows) }
                    )
                }
                item {
                    SettingsActionButton(
                        label = if (state.prefs.showTmdbRows) "Recomendados por app: ACTIVO" else "Recomendados por app: DESACTIVADO",
                        highlighted = state.prefs.showTmdbRows,
                        onClick = { onToggleTmdbRows(!state.prefs.showTmdbRows) }
                    )
                }
                item {
                    SettingsActionButton(
                        label = if (state.prefs.reducedMotion) "Movimiento reducido: ACTIVO" else "Movimiento reducido: NO",
                        highlighted = state.prefs.reducedMotion,
                        onClick = { onToggleReducedMotion(!state.prefs.reducedMotion) }
                    )
                }
                item {
                    SettingsActionButton(
                        label = "Actualizar catálogo",
                        highlighted = false,
                        onClick = onRefreshNow
                    )
                }
                item {
                    val tmdbStatus = when {
                        state.prefs.tmdbProxyUrl.isNotBlank() -> "Proxy TMDB activo"
                        state.prefs.hasCustomTmdbKey -> "Clave TMDB propia"
                        state.prefs.hasTmdbSource -> "TMDB integrado"
                        else -> "Configurar TMDB"
                    }
                    SettingsActionButton(
                        label = tmdbStatus,
                        highlighted = state.prefs.tmdbProxyUrl.isNotBlank() || state.prefs.hasCustomTmdbKey,
                        onClick = onOpenTmdbConfig
                    )
                }
                if (!state.hasTvListingsPermission) {
                    item {
                        SettingsActionButton(
                            label = "Conceder permiso de seguimiento",
                            highlighted = false,
                            onClick = onRequestTvPermission
                        )
                    }
                }
            }
        }

        // 3. Modo Noche, Temporizador de apagado y Remapeo de botones del mando
        val sleepTitle = if (state.sleepTimer.active) {
            "Modo Noche, apagado automático (${state.sleepTimer.remainingMinutesRounded} min restantes) y botones del mando"
        } else {
            "Modo Noche, temporizador de apagado y remapeo de botones del mando"
        }
        SettingsCard(title = sleepTitle) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(NightModeLevel.entries, key = { "nm_${it.name}" }) { level ->
                        SettingsActionButton(
                            label = "Noche: ${level.labelEs}",
                            highlighted = state.prefs.nightModeLevel == level && level != NightModeLevel.OFF,
                            onClick = { onSelectNightMode(level) }
                        )
                    }
                    items(SleepTimerManager.presetMinutes, key = { "st_$it" }) { mins ->
                        val activeMatch = if (mins == 0) {
                            !state.sleepTimer.active
                        } else {
                            state.sleepTimer.active && state.sleepTimer.totalMinutes == mins
                        }
                        SettingsActionButton(
                            label = if (mins == 0) "Apagado: NO" else "Apagar en $mins min",
                            highlighted = activeMatch && mins > 0,
                            onClick = { onSelectSleepTimer(mins) }
                        )
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(RemappableButton.entries, key = { "rb_${it.name}" }) { btn ->
                        val assigned = state.prefs.buttonRemaps[btn] ?: RemapAction.NONE
                        SettingsActionButton(
                            label = "${btn.labelEs}: ${assigned.labelEs}",
                            highlighted = assigned != RemapAction.NONE,
                            onClick = { onCycleButtonRemap(btn) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMeterRow(
    label: String,
    summary: String,
    percent: Int,
    fillColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            )
            Text(
                text = "$percent %",
                style = MaterialTheme.typography.labelMedium.copy(
                    color = fillColor,
                    fontWeight = FontWeight.Bold
                )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MinimalColors.BorderIdle)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((percent.coerceIn(0, 100) / 100f))
                    .height(8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(fillColor)
            )
        }
        Text(
            text = summary,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MinimalColors.Surface)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
        )
        content()
    }
}

@Composable
private fun SettingsActionButton(
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (highlighted) MinimalColors.Accent.copy(alpha = 0.24f) else MinimalColors.SurfaceElevated,
            focusedContainerColor = MinimalColors.Accent,
            contentColor = if (highlighted) Color.White else MinimalColors.TextPrimary,
            focusedContentColor = Color.White
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (reducedMotion) 1.0f else 1.04f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, if (highlighted) MinimalColors.Accent else MinimalColors.BorderIdle),
                shape = RoundedCornerShape(10.dp)
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
                shape = RoundedCornerShape(10.dp)
            )
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}

@Composable
fun AppOptionsDialog(
    app: AppItem,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onStartReorder: () -> Unit,
    onMoveToFront: () -> Unit,
    onToggleHidden: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MinimalColors.Surface)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(text = app.label, style = MaterialTheme.typography.titleLarge)
            Text(text = app.packageName, style = MaterialTheme.typography.labelMedium)
            Spacer(modifier = Modifier.height(6.dp))

            DialogOptionButton("Mover posición con flechas (◀ ▶)", onClick = onStartReorder)
            DialogOptionButton("Mover al principio (posición #1)", onClick = onMoveToFront)
            DialogOptionButton("Abrir aplicación", onClick = {
                onDismiss()
                onOpen()
            })
            DialogOptionButton(
                if (app.isHidden) "Mostrar aplicación de nuevo" else "Ocultar aplicación",
                onClick = onToggleHidden
            )
            DialogOptionButton("Información del sistema / Desinstalar", onClick = {
                onDismiss()
                onOpenAppInfo()
            })
            DialogOptionButton("Cerrar", onClick = onDismiss)
        }
    }
}

@Composable
fun TmdbDetailDialog(
    item: TmdbRecommendation,
    onDismiss: () -> Unit,
    onOpenInProvider: (packageName: String) -> Unit,
    onWatchTrailer: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(640.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MinimalColors.Surface)
        ) {
            val imageUrl = item.backdropUrl ?: item.posterUrl
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                )
            }

            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${item.releaseYear} · ★ ${String.format(Locale.US, "%.1f", item.voteAverage)}",
                        style = MaterialTheme.typography.titleMedium.copy(color = MinimalColors.Accent)
                    )
                }

                Text(
                    text = item.overview,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 5
                )

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (item.availableInstalledApps.isNotEmpty()) {
                        "Incluido en tus suscripciones instaladas (sin pagos extra):"
                    } else {
                        "No detectado en tus suscripciones instaladas en este país:"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = if (item.availableInstalledApps.isNotEmpty()) MinimalColors.Success else MinimalColors.TextMuted
                    )
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(item.availableInstalledApps, key = { it.packageName }) { provider ->
                        SettingsActionButton(
                            label = "Abrir en ${provider.providerName}",
                            highlighted = true,
                            onClick = {
                                onDismiss()
                                onOpenInProvider(provider.packageName)
                            }
                        )
                    }
                    item {
                        SettingsActionButton(
                            label = "Ver tráiler",
                            highlighted = item.availableInstalledApps.isEmpty(),
                            onClick = {
                                onDismiss()
                                onWatchTrailer()
                            }
                        )
                    }
                    item {
                        SettingsActionButton(
                            label = "Cerrar",
                            highlighted = false,
                            onClick = onDismiss
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TmdbConfigDialog(
    currentProxyUrl: String,
    hasCustomKey: Boolean,
    hasAnySource: Boolean,
    onSave: (proxyUrl: String, newApiKey: String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var proxyInput by remember(currentProxyUrl) { mutableStateOf(currentProxyUrl) }
    var apiKeyInput by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MinimalColors.Surface)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Fuente de catálogo TMDB",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = "Puedes usar tu propio proxy HTTPS/LAN (recomendado para no guardar claves en el TV) o ingresar tu propia clave de TMDB. Las claves nunca se muestran en claro.",
                style = MaterialTheme.typography.bodyMedium
            )

            val estado = when {
                currentProxyUrl.isNotBlank() -> "Estado actual: Proxy configurado"
                hasCustomKey -> "Estado actual: Clave propia guardada (oculta)"
                hasAnySource -> "Estado actual: Fuente predeterminada activa"
                else -> "Estado actual: Sin fuente configurada"
            }
            Text(
                text = estado,
                style = MaterialTheme.typography.labelMedium.copy(color = MinimalColors.Accent)
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "URL de Proxy TMDB (opcional, ej. https://mi-proxy.workers.dev/3)",
                    style = MaterialTheme.typography.labelMedium
                )
                TvDialogInputField(
                    value = proxyInput,
                    onValueChange = { proxyInput = it },
                    placeholder = "https://tu-proxy-tmdb/3",
                    masked = false
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Clave API propia de TMDB (opcional, deja vacío para conservar la actual)",
                    style = MaterialTheme.typography.labelMedium
                )
                TvDialogInputField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    placeholder = if (hasCustomKey) "•••••••••••••••• (guardada)" else "Pega tu clave TMDB v3 o Bearer",
                    masked = true
                )
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    SettingsActionButton(
                        label = "Guardar",
                        highlighted = true,
                        onClick = { onSave(proxyInput, apiKeyInput) }
                    )
                }
                if (currentProxyUrl.isNotBlank() || hasCustomKey) {
                    item {
                        SettingsActionButton(
                            label = "Restablecer",
                            highlighted = false,
                            onClick = onClear
                        )
                    }
                }
                item {
                    SettingsActionButton(
                        label = "Cancelar",
                        highlighted = false,
                        onClick = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun TvDialogInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    masked: Boolean
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MinimalColors.SurfaceElevated)
            .onFocusChanged { focused = it.hasFocus }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = if (focused) MinimalColors.TextPrimary.copy(alpha = 0.7f) else MinimalColors.TextMuted
                )
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            cursorBrush = SolidColor(MinimalColors.Accent),
            visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(
                color = MinimalColors.TextPrimary,
                fontSize = 14.sp
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun DialogOptionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MinimalColors.SurfaceElevated,
            focusedContainerColor = MinimalColors.Accent,
            contentColor = MinimalColors.TextPrimary,
            focusedContentColor = Color.White
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
                shape = RoundedCornerShape(10.dp)
            )
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}
