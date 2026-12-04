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
    val panel: Shape = RoundedCornerShape(20.dp),
    val tile: Shape = RoundedCornerShape(12.dp),
    val barTop: Shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
    val segment: Shape = RoundedCornerShape(3.dp),
    val chip: Shape = CircleShape,
)

@Immutable
data class CellSenseSpacing(
    val screenMargin: Dp = 20.dp,
    val detailMargin: Dp = 16.dp,
    val sectionGap: Dp = 28.dp,
    val detailSectionGap: Dp = 16.dp,
    val itemGap: Dp = 12.dp,
    val divider: Dp = 1.dp,
    val touchTarget: Dp = 48.dp,
)

val LocalCellSenseShapes = staticCompositionLocalOf { CellSenseShapes() }
val LocalCellSenseSpacing = staticCompositionLocalOf { CellSenseSpacing() }
