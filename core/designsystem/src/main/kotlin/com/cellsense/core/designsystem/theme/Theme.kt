package com.cellsense.core.designsystem.theme

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

enum class CellSenseThemeMode {
    SYSTEM,
    DARK,
    LIGHT,
}

object CellSenseMotion {
    const val GAUGE_FILL_MS: Int = 600
    const val NUMERAL_ROLL_MS: Int = 150
    const val CHART_DRAW_MS: Int = 400
}

val LocalReducedMotion = staticCompositionLocalOf { false }

object CellSenseTheme {
    val colors: CellSenseColors
        @Composable
        @ReadOnlyComposable
        get() = LocalCellSenseColors.current

    val typography: CellSenseTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalCellSenseTypography.current

    val shapes: CellSenseShapes
        @Composable
        @ReadOnlyComposable
        get() = LocalCellSenseShapes.current

    val spacing: CellSenseSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalCellSenseSpacing.current

    val isReducedMotion: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalReducedMotion.current
}

@Composable
fun CellSenseTheme(
    themeMode: CellSenseThemeMode = CellSenseThemeMode.SYSTEM,
    reducedMotionOverride: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        CellSenseThemeMode.SYSTEM -> isSystemInDarkTheme()
        CellSenseThemeMode.DARK -> true
        CellSenseThemeMode.LIGHT -> false
    }

    val colors = if (darkTheme) DarkCellSenseColors else LightCellSenseColors
    val typography = remember { CellSenseTypography() }
    val shapes = remember { CellSenseShapes() }
    val spacing = remember { CellSenseSpacing() }

    val context = LocalContext.current
    val reducedMotion = reducedMotionOverride ?: remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    CompositionLocalProvider(
        LocalCellSenseColors provides colors,
        LocalCellSenseTypography provides typography,
        LocalCellSenseShapes provides shapes,
        LocalCellSenseSpacing provides spacing,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterialColorScheme(),
            typography = typography.toMaterialTypography(),
            content = content,
        )
    }
}
