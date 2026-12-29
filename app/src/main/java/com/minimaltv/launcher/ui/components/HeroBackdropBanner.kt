package com.minimaltv.launcher.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.minimaltv.launcher.ui.theme.MinimalColors
import kotlinx.coroutines.delay

data class HeroSpotlight(
    val idKey: String,
    val title: String,
    val subtitle: String,
    val overview: String,
    val badge: String,
    val imageUrl: String?
)

/**
 * Hero cinematográfico con backdrop optimizado para TV de 1.4 GB RAM:
 *  - Decodifica estrictamente a 640x360 en RGB_565 (~450 KB por imagen) dentro del caché Coil de 16 MB.
 *  - Debounce de 180 ms para evitar decodificaciones innecesarias al mover rápido con el D-Pad.
 *  - Inspirado en open-ui (Shots 1712892259, MIT): ancla visual única, crossfade sutil,
 *    sin capas que intercepten foco y con soporte de movimiento reducido (intercambio instantáneo).
 */
@Composable
fun HeroBackdropBanner(
    spotlight: HeroSpotlight,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var debouncedSpotlight by remember { mutableStateOf(spotlight) }

    LaunchedEffect(spotlight.idKey, reducedMotion) {
        if (debouncedSpotlight.idKey != spotlight.idKey) {
            if (!reducedMotion) {
                delay(180L)
            }
            debouncedSpotlight = spotlight
        } else {
            debouncedSpotlight = spotlight
        }
    }

    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp)
            .height(176.dp)
            .clip(shape)
            .background(MinimalColors.Surface)
            .border(1.dp, MinimalColors.BorderIdle, shape)
    ) {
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
    }
}
