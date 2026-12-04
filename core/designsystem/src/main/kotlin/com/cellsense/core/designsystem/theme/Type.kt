package com.cellsense.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.cellsense.core.designsystem.R

val BarlowSemiCondensedFontFamily = FontFamily(
    Font(R.font.barlow_semi_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_semi_condensed_semibold, FontWeight.SemiBold),
)

val InstrumentSansFontFamily = FontFamily(
    Font(R.font.instrument_sans_regular, FontWeight.Normal),
    Font(R.font.instrument_sans_semibold, FontWeight.SemiBold),
)

@Immutable
data class CellSenseTypography(
    val heroNumeral: TextStyle = TextStyle(
        fontFamily = BarlowSemiCondensedFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 96.sp,
        lineHeight = 96.sp,
        fontFeatureSettings = "tnum",
    ),
    val readoutNumeral: TextStyle = TextStyle(
        fontFamily = BarlowSemiCondensedFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        fontFeatureSettings = "tnum",
    ),
    val metricNumeral: TextStyle = TextStyle(
        fontFamily = BarlowSemiCondensedFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        fontFeatureSettings = "tnum",
    ),
    val metricCompact: TextStyle = TextStyle(
        fontFamily = BarlowSemiCondensedFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    val unit: TextStyle = TextStyle(
        fontFamily = InstrumentSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    val unitStrong: TextStyle = TextStyle(
        fontFamily = InstrumentSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    val screenTitle: TextStyle = TextStyle(
        fontFamily = InstrumentSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
    ),
    val sectionTitle: TextStyle = TextStyle(
        fontFamily = InstrumentSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    val body: TextStyle = TextStyle(
        fontFamily = InstrumentSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    val bodyStrong: TextStyle = TextStyle(
        fontFamily = InstrumentSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    val label: TextStyle = TextStyle(
        fontFamily = InstrumentSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
    val labelStrong: TextStyle = TextStyle(
        fontFamily = InstrumentSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
)

internal fun CellSenseTypography.toMaterialTypography(): Typography = Typography(
    displayLarge = heroNumeral,
    headlineLarge = screenTitle,
    headlineMedium = readoutNumeral,
    titleLarge = sectionTitle,
    titleMedium = metricCompact,
    bodyLarge = body,
    bodyMedium = unit,
    labelLarge = unitStrong,
    labelMedium = labelStrong,
    labelSmall = label,
)

val LocalCellSenseTypography = staticCompositionLocalOf { CellSenseTypography() }
