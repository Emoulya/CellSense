package com.cellsense.core.designsystem.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class CellSenseShapes(
    val panel: Shape = RoundedCornerShape(16.dp),
    val tile: Shape = RoundedCornerShape(10.dp),
    val control: Shape = RoundedCornerShape(8.dp),
    val barTop: Shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
    val segment: Shape = RoundedCornerShape(3.dp),
    val chip: Shape = RoundedCornerShape(8.dp),
    val pill: Shape = CircleShape,
)

@Immutable
data class CellSenseSpacing(
    val screenMargin: Dp = 16.dp,
    val detailMargin: Dp = 16.dp,
    val sectionGap: Dp = 24.dp,
    val detailSectionGap: Dp = 20.dp,
    val itemGap: Dp = 12.dp,
    val compactGap: Dp = 8.dp,
    val divider: Dp = 1.dp,
    val touchTarget: Dp = 48.dp,
)

val LocalCellSenseShapes = staticCompositionLocalOf { CellSenseShapes() }
val LocalCellSenseSpacing = staticCompositionLocalOf { CellSenseSpacing() }
