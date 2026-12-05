package io.github.fluxism.wattwatch.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * WattWatch Light-Only Precision Telemetry Color System (60 / 30 / 10).
 * Strictly enforces a crisp light color scheme at all times.
 */
object WattColors {
    // 60% Neutral Light Surfaces
    val CanvasBg = Color(0xFFF6F7FB)
    val SurfaceCard = Color(0xFFFFFFFF)
    val SurfaceMuted = Color(0xFFEEF2F7)
    val SurfaceHover = Color(0xFFE6ECF5)
    val BorderHairline = Color(0xFFE2E8F0)
    val BorderStrong = Color(0xFFCBD5E1)

    // 30% Slate Graphite Ink Hierarchy
    val InkPrimary = Color(0xFF0F172A)
    val InkSecondary = Color(0xFF475569)
    val InkMuted = Color(0xFF64748B)

    // 10% Brand Cobalt & Semantic Telemetry Accents
    val Cobalt = Color(0xFF2563EB)
    val CobaltDark = Color(0xFF1D4ED8)
    val CobaltSoft = Color(0xFFEFF6FF)
    val CobaltBorder = Color(0xFFBFDBFE)

    val Emerald = Color(0xFF059669)
    val EmeraldSoft = Color(0xFFECFDF5)
    val EmeraldBorder = Color(0xFFA7F3D0)

    val Amber = Color(0xFFD97706)
    val AmberSoft = Color(0xFFFFFBEB)
    val AmberBorder = Color(0xFFFDE68A)

    val Crimson = Color(0xFFDC2626)
    val CrimsonSoft = Color(0xFFFEF2F2)
    val CrimsonBorder = Color(0xFFFECACA)

    val Violet = Color(0xFF7C3AED)
    val VioletSoft = Color(0xFFF5F3FF)
    val VioletBorder = Color(0xFFDDD6FE)
}

private val WattLightColorScheme = lightColorScheme(
    primary = WattColors.Cobalt,
    onPrimary = Color.White,
    primaryContainer = WattColors.CobaltSoft,
    onPrimaryContainer = WattColors.CobaltDark,
    secondary = WattColors.Emerald,
    onSecondary = Color.White,
    secondaryContainer = WattColors.EmeraldSoft,
    onSecondaryContainer = WattColors.Emerald,
    tertiary = WattColors.Violet,
    onTertiary = Color.White,
    tertiaryContainer = WattColors.VioletSoft,
    onTertiaryContainer = WattColors.Violet,
    background = WattColors.CanvasBg,
    onBackground = WattColors.InkPrimary,
    surface = WattColors.SurfaceCard,
    onSurface = WattColors.InkPrimary,
    surfaceVariant = WattColors.SurfaceMuted,
    onSurfaceVariant = WattColors.InkSecondary,
    outline = WattColors.BorderHairline,
    outlineVariant = WattColors.BorderStrong,
    error = WattColors.Crimson,
    onError = Color.White,
    errorContainer = WattColors.CrimsonSoft,
    onErrorContainer = WattColors.Crimson,
    inverseSurface = WattColors.SurfaceCard,
    inverseOnSurface = WattColors.InkPrimary,
    inversePrimary = WattColors.Cobalt,
)

object WattType {
    val HeroMono = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.8).sp,
        fontFeatureSettings = "tnum",
        color = WattColors.InkPrimary,
    )
    val MetricMono = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
        color = WattColors.InkPrimary,
    )
    val CompactMono = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
        color = WattColors.InkPrimary,
    )
    val MicroMono = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
        color = WattColors.InkSecondary,
    )
}

private val WattTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
        color = WattColors.InkPrimary,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = WattColors.InkPrimary,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = WattColors.InkPrimary,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = WattColors.InkSecondary,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = WattColors.InkMuted,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
        color = WattColors.InkSecondary,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = WattColors.InkMuted,
    ),
)

@Composable
fun WattWatchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WattLightColorScheme,
        typography = WattTypography,
        content = content,
    )
}
