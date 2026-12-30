package com.minimaltv.launcher.ui.components

import android.graphics.Bitmap
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.minimaltv.launcher.data.model.AppRecommendationRow
import com.minimaltv.launcher.data.model.NativeRecommendation
import com.minimaltv.launcher.data.model.TmdbRecommendation
import com.minimaltv.launcher.ui.theme.MinimalColors
import kotlinx.coroutines.delay
import java.util.Locale

data class HeroSpotlight(
    val idKey: String,
    val title: String,
    val subtitle: String,
    val overview: String,
    val badge: String,
    val imageUrl: String?
)

sealed class HeroCarouselAction {
    data class OpenNative(val item: NativeRecommendation) : HeroCarouselAction()
    data class OpenTmdb(val item: TmdbRecommendation) : HeroCarouselAction()
}

data class HeroCarouselEntry(
    val spotlight: HeroSpotlight,
    val action: HeroCarouselAction
)

internal fun buildHeroCarouselEntries(
    watchNext: List<NativeRecommendation>,
    perAppRecommendations: List<AppRecommendationRow>,
    maxEntries: Int = 12
): List<HeroCarouselEntry> {
    val entries = mutableListOf<HeroCarouselEntry>()
    val seenKeys = LinkedHashSet<String>()

    for (item in watchNext) {
        if (entries.size >= maxEntries) break
        val spotlight = HeroSpotlight(
            idKey = "wn_${item.packageName}_${item.id}",
            title = item.title,
            subtitle = item.subtitle ?: "Continuar viendo",
            overview = "Retoma exactamente donde lo dejaste en ${item.appName}.",
            badge = "Seguir viendo · ${item.appName}",
            imageUrl = item.posterUrl
        )
        if (seenKeys.add(spotlight.idKey)) {
            entries.add(HeroCarouselEntry(spotlight, HeroCarouselAction.OpenNative(item)))
        }
    }

    for (row in perAppRecommendations) {
        for (item in row.items.take(2)) {
            if (entries.size >= maxEntries) break
            val ratingText = if (item.voteAverage > 0.0) {
                "★ ${String.format(Locale.US, "%.1f", item.voteAverage)}"
            } else {
                ""
            }
            val meta = listOf(item.mediaType.labelEs, item.releaseYear, ratingText)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            val spotlight = HeroSpotlight(
                idKey = "tmdb_${row.packageName}_${item.mediaType.name}_${item.id}",
                title = item.title,
                subtitle = meta,
                overview = item.overview,
                badge = "Incluido en ${row.appName}",
                imageUrl = item.backdropUrl ?: item.posterUrl
            )
            if (seenKeys.add(spotlight.idKey)) {
                entries.add(HeroCarouselEntry(spotlight, HeroCarouselAction.OpenTmdb(item)))
            }
        }
        if (entries.size >= maxEntries) break
    }

    return entries
}

internal fun stepHeroIndex(currentIndex: Int, delta: Int, count: Int): Int {
    if (count <= 1) return 0
    val safeCurrent = currentIndex.coerceIn(0, count - 1)
    return ((safeCurrent + delta) % count + count) % count
}

/**
 * Hero cinematográfico interactivo (176 dp) optimizado para TV de 1.4 GB RAM:
 *  - Decodifica estrictamente a 640x360 en RGB_565 (~450 KB por imagen) dentro del caché Coil de 16 MB.
 *  - Soporta foco D-Pad: ◀ ▶ cambian el título destacado, OK abre o continúa el título actual.
 *  - ▲ y ▼ se dejan libres para navegar hacia la barra superior y hacia "Mis aplicaciones".
 */
@Composable
fun HeroBackdropBanner(
    spotlight: HeroSpotlight,
    currentIndex: Int = 0,
    totalCount: Int = 1,
    reducedMotion: Boolean = false,
    onFocused: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    onOpen: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var debouncedSpotlight by remember { mutableStateOf(spotlight) }
    var isFocused by remember { mutableStateOf(false) }

    LaunchedEffect(spotlight.idKey, reducedMotion) {
        if (debouncedSpotlight.idKey != spotlight.idKey) {
            if (!reducedMotion) {
                delay(120L)
            }
            debouncedSpotlight = spotlight
        } else {
            debouncedSpotlight = spotlight
        }
    }

    val shape = RoundedCornerShape(18.dp)
    Surface(
        onClick = onOpen,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp)
            .height(176.dp)
            .onFocusChanged { focusState ->
                isFocused = focusState.isFocused
                if (focusState.isFocused) {
                    onFocused()
                }
            }
            .onPreviewKeyEvent { keyEvent ->
                if (totalCount <= 1) return@onPreviewKeyEvent false
                val code = keyEvent.nativeKeyEvent.keyCode
                if (code == AndroidKeyEvent.KEYCODE_DPAD_LEFT || code == AndroidKeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (keyEvent.type == KeyEventType.KeyDown) {
                        if (code == AndroidKeyEvent.KEYCODE_DPAD_LEFT) onPrevious() else onNext()
                    }
                    return@onPreviewKeyEvent true
                }
                false
            },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MinimalColors.Surface,
            focusedContainerColor = MinimalColors.Surface
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, MinimalColors.BorderIdle),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(
                    2.5.dp,
                    if (reducedMotion) Color.White else MinimalColors.Accent
                ),
                shape = shape
            )
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Capa de imagen backdrop (640x360 RGB_565 ~450 KB)
            val imageUrl = debouncedSpotlight.imageUrl
            if (!imageUrl.isNullOrBlank()) {
                val request = remember(imageUrl, reducedMotion) {
                    ImageRequest.Builder(context)
                        .data(imageUrl)
                        .size(640, 360)
                        .bitmapConfig(Bitmap.Config.RGB_565)
                        .crossfade(if (reducedMotion) 0 else 200)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = debouncedSpotlight.title,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.CenterEnd,
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .fillMaxHeight()
                        .align(Alignment.CenterEnd)
                )
            }

            // Gradiente cinematográfico izquierda -> derecha y abajo -> arriba para contraste 100 % legible
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to MinimalColors.Background,
                            0.36f to MinimalColors.Background.copy(alpha = 0.96f),
                            0.66f to MinimalColors.Background.copy(alpha = 0.58f),
                            1.0f to Color.Transparent
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.20f),
                            0.65f to Color.Transparent,
                            1.0f to MinimalColors.Background.copy(alpha = 0.78f)
                        )
                    )
            )

            // Contenido textual con transición limpia (o intercambio instantáneo en movimiento reducido)
            AnimatedContent(
                targetState = debouncedSpotlight,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                    }
                },
                label = "hero_spotlight_text",
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.62f)
                    .padding(horizontal = 24.dp, vertical = 18.dp)
            ) { current ->
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MinimalColors.Accent)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = current.badge.uppercase(),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.6.sp
                                ),
                                maxLines = 1
                            )
                        }
                        if (current.subtitle.isNotBlank()) {
                            Text(
                                text = current.subtitle,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = MinimalColors.TextSecondary,
                                    fontSize = 12.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Text(
                        text = current.title,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )

                    if (current.overview.isNotBlank()) {
                        Text(
                            text = current.overview,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = MinimalColors.TextSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }

            // Indicadores de carrusel (si hay varios títulos) y guía discreta al enfocar
            if (totalCount > 1 || isFocused) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isFocused) {
                        Text(
                            text = if (totalCount > 1) "◀ ▶ Cambiar · OK abrir" else "OK abrir",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 11.sp
                            )
                        )
                    }
                    if (totalCount > 1) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            repeat(totalCount) { idx ->
                                val active = idx == currentIndex
                                Box(
                                    modifier = Modifier
                                        .height(5.dp)
                                        .width(if (active) 16.dp else 6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            if (active) MinimalColors.Accent else Color.White.copy(alpha = 0.35f)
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
