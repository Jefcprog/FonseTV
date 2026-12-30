package com.minimaltv.launcher.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SettingsInputHdmi
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.minimaltv.launcher.data.model.AppItem
import com.minimaltv.launcher.data.model.TvInputItem
import com.minimaltv.launcher.ui.LauncherUiState
import com.minimaltv.launcher.ui.components.AppTileCard
import com.minimaltv.launcher.ui.theme.LocalReducedMotion
import com.minimaltv.launcher.ui.theme.MinimalColors
import com.minimaltv.launcher.ui.theme.resolveReducedMotionFocusScale

@Composable
fun AllAppsScreen(
    state: LauncherUiState,
    onLaunchApp: (AppItem) -> Unit,
    onOpenAppMenu: (AppItem) -> Unit,
    onToggleEditMode: () -> Unit,
    onMoveApp: (AppItem, Int) -> Unit,
    onFinishReorder: () -> Unit,
    onToggleShowHidden: () -> Unit
) {
    val displayedApps = if (state.showHiddenInAppsTab) state.allApps else state.visibleApps
    val hiddenCount = state.allApps.count { it.isHidden }
    val reducedMotion = LocalReducedMotion.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Mis aplicaciones (${displayedApps.size})",
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = when {
                        state.reorderingPackage != null ->
                            "Usa las flechas ◀ ▶ para mover la aplicación · Pulsa OK al terminar."
                        state.isEditMode ->
                            "Modo organizar activo: pulsa OK sobre cualquier app para ordenarla u ocultarla."
                        else ->
                            "Las apps del sistema vienen ocultas por defecto. Pulsa Organizar para ordenar u ocultar apps."
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = if (state.reorderingPackage != null) MinimalColors.Accent else MinimalColors.TextSecondary
                    )
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    onClick = onToggleEditMode,
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (state.isEditMode) MinimalColors.Accent.copy(alpha = 0.25f) else MinimalColors.Surface,
                        focusedContainerColor = MinimalColors.Accent,
                        contentColor = if (state.isEditMode) Color.White else MinimalColors.TextPrimary,
                        focusedContentColor = Color.White
                    ),
                    scale = ClickableSurfaceDefaults.scale(
                        focusedScale = resolveReducedMotionFocusScale(reducedMotion, 1.04f)
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(
                            border = BorderStroke(
                                1.dp,
                                if (state.isEditMode) MinimalColors.Accent else MinimalColors.BorderIdle
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ),
                        focusedBorder = Border(
                            border = BorderStroke(2.dp, Color.White),
                            shape = RoundedCornerShape(10.dp)
                        )
                    )
                ) {
                    Text(
                        text = if (state.isEditMode) "Listo" else "Organizar apps",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }

                Surface(
                    onClick = onToggleShowHidden,
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = MinimalColors.Surface,
                        focusedContainerColor = MinimalColors.Accent,
                        contentColor = MinimalColors.TextPrimary,
                        focusedContentColor = Color.White
                    ),
                    scale = ClickableSurfaceDefaults.scale(
                        focusedScale = resolveReducedMotionFocusScale(reducedMotion, 1.04f)
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(
                            border = BorderStroke(1.dp, MinimalColors.BorderIdle),
                            shape = RoundedCornerShape(10.dp)
                        ),
                        focusedBorder = Border(
                            border = BorderStroke(2.dp, Color.White),
                            shape = RoundedCornerShape(10.dp)
                        )
                    )
                ) {
                    Text(
                        text = if (state.showHiddenInAppsTab) {
                            "Esconder ocultas"
                        } else {
                            "Mostrar ocultas ($hiddenCount)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 178.dp),
            contentPadding = PaddingValues(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(
                items = displayedApps,
                key = { it.packageName }
            ) { app ->
                AppTileCard(
                    app = app,
                    isEditMode = state.isEditMode,
                    isBeingReordered = state.reorderingPackage == app.packageName,
                    onClick = { onLaunchApp(app) },
                    onOpenMenu = { onOpenAppMenu(app) },
                    onMoveLeft = { onMoveApp(app, -1) },
                    onMoveRight = { onMoveApp(app, 1) },
                    onFinishReorder = onFinishReorder
                )
            }
        }
    }
}

@Composable
fun InputsScreen(
    inputs: List<TvInputItem>,
    onSelectInput: (TvInputItem) -> Unit,
    onOpenSystemSettings: () -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp)
            .padding(bottom = 36.dp)
    ) {
        Text(
            text = "Entradas HDMI y fuentes",
            style = MaterialTheme.typography.headlineMedium
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Pulsa OK sobre una entrada para cambiar directamente.",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.height(20.dp))

        if (inputs.isEmpty()) {
            Text(
                text = "No se detectaron entradas HDMI disponibles desde el sistema. Puedes usar el botón de Entradas del control remoto o abrir Ajustes del televisor.",
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(16.dp))
            Surface(
                onClick = onOpenSystemSettings,
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = MinimalColors.SurfaceElevated,
                    focusedContainerColor = MinimalColors.Accent,
                    contentColor = MinimalColors.TextPrimary,
                    focusedContentColor = Color.White
                ),
                scale = ClickableSurfaceDefaults.scale(
                    focusedScale = resolveReducedMotionFocusScale(reducedMotion, 1.04f)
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
                Text(
                    text = "Abrir Ajustes del televisor",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        } else {
            // Divide equitativamente todo el espacio disponible entre las entradas activas (ej. 3 tarjetas grandes)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                inputs.forEach { input ->
                    Surface(
                        onClick = { onSelectInput(input) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = MinimalColors.Surface,
                            focusedContainerColor = MinimalColors.SurfaceElevated
                        ),
                        scale = ClickableSurfaceDefaults.scale(
                            focusedScale = resolveReducedMotionFocusScale(reducedMotion, 1.03f)
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                border = BorderStroke(1.5.dp, MinimalColors.BorderIdle),
                                shape = RoundedCornerShape(20.dp)
                            ),
                            focusedBorder = Border(
                                border = BorderStroke(
                                    3.dp,
                                    if (reducedMotion) Color.White else MinimalColors.Accent
                                ),
                                shape = RoundedCornerShape(20.dp)
                            )
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(28.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(CircleShape)
                                    .background(MinimalColors.Background),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (input.isHdmi) Icons.Rounded.SettingsInputHdmi else Icons.Rounded.Tv,
                                    contentDescription = input.label,
                                    tint = MinimalColors.Accent,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(22.dp))
                            Text(
                                text = input.label,
                                style = MaterialTheme.typography.headlineMedium
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (input.isConnected) MinimalColors.Success else MinimalColors.TextMuted
                                        )
                                )
                                Text(
                                    text = if (input.isConnected) "Conectado" else "Sin señal",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        color = MinimalColors.TextSecondary
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
