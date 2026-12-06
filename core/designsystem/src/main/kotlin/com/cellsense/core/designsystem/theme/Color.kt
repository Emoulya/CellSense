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
    background = Color(0xFFF4F6F9),
    surface = Color(0xFFFFFFFF),
    surfaceRaised = Color(0xFFE9EEF4),
    outline = Color(0xFFD6DEE7),
    onSurface = Color(0xFF0F172A),
    onSurfaceMuted = Color(0xFF526072),
    charge = Color(0xFFB45309),
    chargeFill = Color(0xFFF59E0B),
    onCharge = Color(0xFF1F1300),
    discharge = Color(0xFF0284C7),
    onDischarge = Color(0xFFFFFFFF),
    positive = Color(0xFF15803D),
    negative = Color(0xFFDC2626),
)

val DarkCellSenseColors = CellSenseColors(
    isDark = true,
    background = Color(0xFF0B0E14),
    surface = Color(0xFF12171F),
    surfaceRaised = Color(0xFF1A212C),
    outline = Color(0xFF252E3B),
    onSurface = Color(0xFFEDF1F5),
    onSurfaceMuted = Color(0xFF8D98A8),
    charge = Color(0xFFF5A623),
    chargeFill = Color(0xFFFFB224),
    onCharge = Color(0xFF231600),
    discharge = Color(0xFF38BDF8),
    onDischarge = Color(0xFF061A26),
    positive = Color(0xFF34D399),
    negative = Color(0xFFEF5350),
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
