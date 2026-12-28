package com.cellsense.feature.widget.theme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.glance.unit.ColorProvider
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import com.cellsense.core.designsystem.theme.CellSenseColors
import com.cellsense.core.designsystem.theme.DarkCellSenseColors
import com.cellsense.core.designsystem.theme.LightCellSenseColors
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.ThemePreference
import com.cellsense.feature.widget.model.WidgetBackgroundStyle
import com.cellsense.feature.widget.model.WidgetThemeMode
import java.util.Locale

data class WidgetPalette(
    val isDark: Boolean,
    val base: CellSenseColors,
    val backgroundColor: Color,
    val cardColor: Color,
    val outlineColor: Color,
) {
    val background: ColorProvider get() = ColorProvider(backgroundColor)
    val card: ColorProvider get() = ColorProvider(cardColor)
    val outline: ColorProvider get() = ColorProvider(outlineColor)
    val onSurface: ColorProvider get() = ColorProvider(base.onSurface)
    val onSurfaceMuted: ColorProvider get() = ColorProvider(base.onSurfaceMuted)
    val charge: ColorProvider get() = ColorProvider(base.charge)
    val chargeFill: ColorProvider get() = ColorProvider(base.chargeFill)
    val discharge: ColorProvider get() = ColorProvider(base.discharge)
    val positive: ColorProvider get() = ColorProvider(base.positive)
    val negative: ColorProvider get() = ColorProvider(base.negative)
}

object WidgetThemeResolver {

    fun isDarkSystem(context: Context): Boolean {
        val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightMask == Configuration.UI_MODE_NIGHT_YES
    }

    fun resolveIsDark(
        widgetThemeMode: WidgetThemeMode,
        appThemePreference: ThemePreference,
        isSystemDark: Boolean,
    ): Boolean = when (widgetThemeMode) {
        WidgetThemeMode.DARK -> true
        WidgetThemeMode.LIGHT -> false
        WidgetThemeMode.SYSTEM -> isSystemDark
        WidgetThemeMode.FOLLOW_APP -> when (appThemePreference) {
            ThemePreference.DARK -> true
            ThemePreference.LIGHT -> false
            ThemePreference.SYSTEM -> isSystemDark
        }
    }

    fun palette(
        isDark: Boolean,
        backgroundStyle: WidgetBackgroundStyle,
    ): WidgetPalette {
        val base = if (isDark) DarkCellSenseColors else LightCellSenseColors
        val bgAlpha = backgroundStyle.alpha
        val cardAlpha = when (backgroundStyle) {
            WidgetBackgroundStyle.SOLID -> 1.0f
            WidgetBackgroundStyle.TRANSLUCENT -> 0.80f
            WidgetBackgroundStyle.GLASS -> 0.56f
        }
        val outlineAlpha = when (backgroundStyle) {
            WidgetBackgroundStyle.SOLID -> 1.0f
            WidgetBackgroundStyle.TRANSLUCENT -> 0.72f
            WidgetBackgroundStyle.GLASS -> 0.55f
        }
        return WidgetPalette(
            isDark = isDark,
            base = base,
            backgroundColor = base.surface.copy(alpha = bgAlpha),
            cardColor = base.surfaceRaised.copy(alpha = cardAlpha),
            outlineColor = base.outline.copy(alpha = outlineAlpha),
        )
    }

    fun localizedContext(
        baseContext: Context,
        language: AppLanguage,
    ): Context {
        val localeTag = if (language == AppLanguage.INDONESIAN) "in" else "en"
        val locale = Locale.forLanguageTag(localeTag)
        val config = Configuration(baseContext.resources.configuration)
        config.setLocale(locale)
        return baseContext.createConfigurationContext(config)
    }
}

object WidgetTypography {
    val CondensedFamily: FontFamily = FontFamily("sans-serif-condensed")
    val BodyFamily: FontFamily = FontFamily.SansSerif

    fun heroLarge(color: ColorProvider) = TextStyle(
        color = color,
        fontSize = 36.sp,
        fontWeight = FontWeight.Medium,
        fontFamily = CondensedFamily,
    )

    fun heroMedium(color: ColorProvider) = TextStyle(
        color = color,
        fontSize = 30.sp,
        fontWeight = FontWeight.Medium,
        fontFamily = CondensedFamily,
    )

    fun heroStrip(color: ColorProvider) = TextStyle(
        color = color,
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = CondensedFamily,
    )

    fun metricValue(color: ColorProvider) = TextStyle(
        color = color,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = CondensedFamily,
    )

    fun metricValueCompact(color: ColorProvider) = TextStyle(
        color = color,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = CondensedFamily,
    )

    fun label(color: ColorProvider) = TextStyle(
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.Normal,
        fontFamily = BodyFamily,
    )

    fun labelStrong(color: ColorProvider) = TextStyle(
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        fontFamily = BodyFamily,
    )

    fun caption(color: ColorProvider) = TextStyle(
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        fontFamily = BodyFamily,
    )
}
