package io.github.fluxism.wattwatch.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class ThemeMode(val key: String, val label: String) {
    LIGHT("light", "Light"),
    DARK("dark", "Dark"),
    SYSTEM("system", "System");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: LIGHT
    }
}

/**
 * WattWatch Precision Telemetry Color System (60 / 30 / 10).
 * Supports both crisp Light (default) and Deep Slate Dark telemetry palettes.
 */
@Immutable
data class WattPalette(
    val isDark: Boolean,
    // 60% Neutral Surfaces
    val canvasBg: Color,
    val surfaceCard: Color,
    val surfaceMuted: Color,
    val surfaceHover: Color,
    val borderHairline: Color,
    val borderStrong: Color,

    // 30% Ink Hierarchy
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,

    // 10% Brand Cobalt & Semantic Telemetry Accents
    val cobalt: Color,
    val cobaltDark: Color,
    val cobaltSoft: Color,
    val cobaltBorder: Color,

    val emerald: Color,
    val emeraldSoft: Color,
    val emeraldBorder: Color,

    val amber: Color,
    val amberSoft: Color,
    val amberBorder: Color,

    val crimson: Color,
    val crimsonSoft: Color,
    val crimsonBorder: Color,

    val violet: Color,
    val violetSoft: Color,
    val violetBorder: Color,
)

val WattLightPalette = WattPalette(
    isDark = false,
    canvasBg = Color(0xFFF6F7FB),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFEEF2F7),
    surfaceHover = Color(0xFFE6ECF5),
    borderHairline = Color(0xFFE2E8F0),
    borderStrong = Color(0xFFCBD5E1),

    inkPrimary = Color(0xFF0F172A),
    inkSecondary = Color(0xFF475569),
    inkMuted = Color(0xFF64748B),

    cobalt = Color(0xFF2563EB),
    cobaltDark = Color(0xFF1D4ED8),
    cobaltSoft = Color(0xFFEFF6FF),
    cobaltBorder = Color(0xFFBFDBFE),

    emerald = Color(0xFF059669),
    emeraldSoft = Color(0xFFECFDF5),
    emeraldBorder = Color(0xFFA7F3D0),

    amber = Color(0xFFD97706),
    amberSoft = Color(0xFFFFFBEB),
    amberBorder = Color(0xFFFDE68A),

    crimson = Color(0xFFDC2626),
    crimsonSoft = Color(0xFFFEF2F2),
    crimsonBorder = Color(0xFFFECACA),

    violet = Color(0xFF7C3AED),
    violetSoft = Color(0xFFF5F3FF),
    violetBorder = Color(0xFFDDD6FE),
)

val WattDarkPalette = WattPalette(
    isDark = true,
    canvasBg = Color(0xFF0B1120),
    surfaceCard = Color(0xFF111827),
    surfaceMuted = Color(0xFF1E293B),
    surfaceHover = Color(0xFF273449),
    borderHairline = Color(0xFF1F2D42),
    borderStrong = Color(0xFF334155),

    inkPrimary = Color(0xFFF1F5F9),
    inkSecondary = Color(0xFFCBD5E1),
    inkMuted = Color(0xFF94A3B8),

    cobalt = Color(0xFF60A5FA),
    cobaltDark = Color(0xFF93C5FD),
    cobaltSoft = Color(0xFF172554),
    cobaltBorder = Color(0xFF1E3A8A),

    emerald = Color(0xFF34D399),
    emeraldSoft = Color(0xFF063026),
    emeraldBorder = Color(0xFF065F46),

    amber = Color(0xFFFBBF24),
    amberSoft = Color(0xFF332005),
    amberBorder = Color(0xFF78350F),

    crimson = Color(0xFFF87171),
    crimsonSoft = Color(0xFF3B1116),
    crimsonBorder = Color(0xFF7F1D1D),

    violet = Color(0xFFA78BFA),
    violetSoft = Color(0xFF241747),
    violetBorder = Color(0xFF4C1D95),
)

val LocalWattPalette = staticCompositionLocalOf { WattLightPalette }

object WattColors {
    val isDark: Boolean
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.isDark

    val CanvasBg: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.canvasBg
    val SurfaceCard: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.surfaceCard
    val SurfaceMuted: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.surfaceMuted
    val SurfaceHover: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.surfaceHover
    val BorderHairline: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.borderHairline
    val BorderStrong: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.borderStrong

    val InkPrimary: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.inkPrimary
    val InkSecondary: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.inkSecondary
    val InkMuted: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.inkMuted

    val Cobalt: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.cobalt
    val CobaltDark: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.cobaltDark
    val CobaltSoft: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.cobaltSoft
    val CobaltBorder: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.cobaltBorder

    val Emerald: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.emerald
    val EmeraldSoft: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.emeraldSoft
    val EmeraldBorder: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.emeraldBorder

    val Amber: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.amber
    val AmberSoft: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.amberSoft
    val AmberBorder: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.amberBorder

    val Crimson: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.crimson
    val CrimsonSoft: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.crimsonSoft
    val CrimsonBorder: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.crimsonBorder

    val Violet: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.violet
    val VioletSoft: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.violetSoft
    val VioletBorder: Color
        @Composable @ReadOnlyComposable get() = LocalWattPalette.current.violetBorder
}

private val WattLightColorScheme = lightColorScheme(
    primary = WattLightPalette.cobalt,
    onPrimary = Color.White,
    primaryContainer = WattLightPalette.cobaltSoft,
    onPrimaryContainer = WattLightPalette.cobaltDark,
    secondary = WattLightPalette.emerald,
    onSecondary = Color.White,
    secondaryContainer = WattLightPalette.emeraldSoft,
    onSecondaryContainer = WattLightPalette.emerald,
    tertiary = WattLightPalette.violet,
    onTertiary = Color.White,
    tertiaryContainer = WattLightPalette.violetSoft,
    onTertiaryContainer = WattLightPalette.violet,
    background = WattLightPalette.canvasBg,
    onBackground = WattLightPalette.inkPrimary,
    surface = WattLightPalette.surfaceCard,
    onSurface = WattLightPalette.inkPrimary,
    surfaceVariant = WattLightPalette.surfaceMuted,
    onSurfaceVariant = WattLightPalette.inkSecondary,
    outline = WattLightPalette.borderHairline,
    outlineVariant = WattLightPalette.borderStrong,
    error = WattLightPalette.crimson,
    onError = Color.White,
    errorContainer = WattLightPalette.crimsonSoft,
    onErrorContainer = WattLightPalette.crimson,
    inverseSurface = WattLightPalette.surfaceCard,
    inverseOnSurface = WattLightPalette.inkPrimary,
    inversePrimary = WattLightPalette.cobalt,
)

private val WattDarkColorScheme = darkColorScheme(
    primary = WattDarkPalette.cobalt,
    onPrimary = WattDarkPalette.canvasBg,
    primaryContainer = WattDarkPalette.cobaltSoft,
    onPrimaryContainer = WattDarkPalette.cobaltDark,
    secondary = WattDarkPalette.emerald,
    onSecondary = WattDarkPalette.canvasBg,
    secondaryContainer = WattDarkPalette.emeraldSoft,
    onSecondaryContainer = WattDarkPalette.emerald,
    tertiary = WattDarkPalette.violet,
    onTertiary = WattDarkPalette.canvasBg,
    tertiaryContainer = WattDarkPalette.violetSoft,
    onTertiaryContainer = WattDarkPalette.violet,
    background = WattDarkPalette.canvasBg,
    onBackground = WattDarkPalette.inkPrimary,
    surface = WattDarkPalette.surfaceCard,
    onSurface = WattDarkPalette.inkPrimary,
    surfaceVariant = WattDarkPalette.surfaceMuted,
    onSurfaceVariant = WattDarkPalette.inkSecondary,
    outline = WattDarkPalette.borderHairline,
    outlineVariant = WattDarkPalette.borderStrong,
    error = WattDarkPalette.crimson,
    onError = WattDarkPalette.canvasBg,
    errorContainer = WattDarkPalette.crimsonSoft,
    onErrorContainer = WattDarkPalette.crimson,
    inverseSurface = WattDarkPalette.surfaceCard,
    inverseOnSurface = WattDarkPalette.inkPrimary,
    inversePrimary = WattDarkPalette.cobalt,
)

object WattType {
    val HeroMono: TextStyle
        @Composable @ReadOnlyComposable get() = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 34.sp,
            lineHeight = 40.sp,
            letterSpacing = (-0.8).sp,
            fontFeatureSettings = "tnum",
            color = LocalWattPalette.current.inkPrimary,
        )
    val MetricMono: TextStyle
        @Composable @ReadOnlyComposable get() = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 22.sp,
            fontFeatureSettings = "tnum",
            color = LocalWattPalette.current.inkPrimary,
        )
    val CompactMono: TextStyle
        @Composable @ReadOnlyComposable get() = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontFeatureSettings = "tnum",
            color = LocalWattPalette.current.inkPrimary,
        )
    val MicroMono: TextStyle
        @Composable @ReadOnlyComposable get() = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontFeatureSettings = "tnum",
            color = LocalWattPalette.current.inkSecondary,
        )
}

private fun wattTypography(palette: WattPalette): Typography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
        color = palette.inkPrimary,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = palette.inkPrimary,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = palette.inkPrimary,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = palette.inkSecondary,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = palette.inkMuted,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
        color = palette.inkSecondary,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = palette.inkMuted,
    ),
)

@Composable
fun WattWatchTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) WattDarkPalette else WattLightPalette
    val colorScheme = if (darkTheme) WattDarkColorScheme else WattLightColorScheme
    val typography = remember(palette) { wattTypography(palette) }

    CompositionLocalProvider(LocalWattPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
