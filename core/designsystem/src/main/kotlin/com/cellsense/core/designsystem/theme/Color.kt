package com.cellsense.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class CellSenseColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val outline: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val charge: Color,
    val chargeFill: Color,
    val onCharge: Color,
    val discharge: Color,
    val onDischarge: Color,
    val positive: Color,
    val negative: Color,
)

val LightCellSenseColors = CellSenseColors(
    isDark = false,
    background = Color(0xFFEEF3F6),
    surface = Color(0xFFFFFFFF),
    surfaceRaised = Color(0xFFE1EAEF),
    outline = Color(0xFFC5D4DC),
    onSurface = Color(0xFF0D1B24),
    onSurfaceMuted = Color(0xFF546B78),
    charge = Color(0xFFB86E00),
    chargeFill = Color(0xFFFFB224),
    onCharge = Color(0xFF201500),
    discharge = Color(0xFF0B7FA6),
    onDischarge = Color(0xFFFFFFFF),
    positive = Color(0xFF12805F),
    negative = Color(0xFFC93C3C),
)

val DarkCellSenseColors = CellSenseColors(
    isDark = true,
    background = Color(0xFF0D1B24),
    surface = Color(0xFF14262F),
    surfaceRaised = Color(0xFF1B323D),
    outline = Color(0xFF2C4654),
    onSurface = Color(0xFFE8F1F5),
    onSurfaceMuted = Color(0xFF8FA9B7),
    charge = Color(0xFFFFB224),
    chargeFill = Color(0xFFFFB224),
    onCharge = Color(0xFF2A1B00),
    discharge = Color(0xFF4FC3E8),
    onDischarge = Color(0xFF0D1B24),
    positive = Color(0xFF5BD6B0),
    negative = Color(0xFFFF6B6B),
)

internal fun CellSenseColors.toMaterialColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = charge,
        onPrimary = onCharge,
        secondary = discharge,
        onSecondary = onDischarge,
        tertiary = positive,
        background = background,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceRaised,
        onSurfaceVariant = onSurfaceMuted,
        outline = outline,
        outlineVariant = outline,
        error = negative,
        onError = Color(0xFF2B0000),
    )
} else {
    lightColorScheme(
        primary = charge,
        onPrimary = onCharge,
        secondary = discharge,
        onSecondary = onDischarge,
        tertiary = positive,
        background = background,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceRaised,
        onSurfaceVariant = onSurfaceMuted,
        outline = outline,
        outlineVariant = outline,
        error = negative,
        onError = Color.White,
    )
}

val LocalCellSenseColors = staticCompositionLocalOf { DarkCellSenseColors }
