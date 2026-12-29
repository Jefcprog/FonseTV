package com.minimaltv.launcher.ui.theme

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme

/**
 * Indica si el modo de movimiento reducido está activo (por preferencia de Fonse TV
 * o por escala de animaciones del sistema Android TV = 0).
 * Referencia: 21ar/open-ui (MIT) - Shots 1712892259 y 1039538186.
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

object MinimalColors {
    // Paleta estricta: Rojo, Negro y Gris (optimizada para negros puros en Mini-LED / 4K)
    val Background = Color(0xFF070709)
    val Surface = Color(0xFF141418)
    val SurfaceElevated = Color(0xFF202026)
    val Accent = Color(0xFFE50914)
    val AccentSoft = Color(0xFFB91C1C)
    val Success = Color(0xFFE5E7EB) // Gris plata claro para badges secundarios sin salir de la paleta
    val TextPrimary = Color(0xFFF4F4F5)
    val TextSecondary = Color(0xFFA1A1AA)
    val TextMuted = Color(0xFF71717A)
    val BorderIdle = Color(0xFF27272A)
    val Danger = Color(0xFFF87171)
}

private val MinimalDarkColorScheme = darkColorScheme(
    primary = MinimalColors.Accent,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF3B0A0D),
    onPrimaryContainer = MinimalColors.TextPrimary,
    secondary = Color(0xFFD4D4D8),
    onSecondary = Color(0xFF09090B),
    background = MinimalColors.Background,
    onBackground = MinimalColors.TextPrimary,
    surface = MinimalColors.Surface,
    onSurface = MinimalColors.TextPrimary,
    surfaceVariant = MinimalColors.SurfaceElevated,
    onSurfaceVariant = MinimalColors.TextSecondary,
    error = MinimalColors.Danger
)

private val MinimalTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
        color = MinimalColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = MinimalColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.Medium,
        color = MinimalColors.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 22.sp,
        color = MinimalColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 18.sp,
        color = MinimalColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = MinimalColors.TextSecondary
    )
)

@Composable
fun MinimalTvTheme(
    forceReducedMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemReduced = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
    CompositionLocalProvider(LocalReducedMotion provides (forceReducedMotion || systemReduced)) {
        MaterialTheme(
            colorScheme = MinimalDarkColorScheme,
            typography = MinimalTypography,
            content = content
        )
    }
}
