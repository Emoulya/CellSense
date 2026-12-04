package com.cellsense.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode

/**
 * Compact segmented control wrapped in a single rounded border container.
 * Used for History ("7 days" | "1 month"), Usage ("By battery" | "By time"),
 * and Settings ("Bahasa Indonesia" | "English", "°C" | "°F", "System" | "Dark" | "Light").
 */
@Composable
fun <T> SegmentedPillBar(
    options: List<T>,
    selectedOption: T,
    onOptionSelected: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
    pillHeight: Dp = 32.dp,
    horizontalPadding: Dp = 14.dp,
    compactText: Boolean = false,
) {
    val colors = CellSenseTheme.colors
    Row(
        modifier = modifier
            .clip(CellSenseTheme.shapes.chip)
            .background(colors.surface)
            .border(1.dp, colors.outline, CellSenseTheme.shapes.chip)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val isSelected = option == selectedOption
            val textStyle = when {
                compactText && isSelected -> CellSenseTheme.typography.labelStrong
                compactText -> CellSenseTheme.typography.label
                isSelected -> CellSenseTheme.typography.unitStrong
                else -> CellSenseTheme.typography.unit
            }
            Box(
                modifier = Modifier
                    .height(pillHeight)
                    .clip(CellSenseTheme.shapes.chip)
                    .background(if (isSelected) colors.surfaceRaised else Color.Transparent)
                    .clickable(
                        role = Role.RadioButton,
                        onClick = { onOptionSelected(option) },
                    )
                    .semantics {
                        selected = isSelected
                    }
                    .padding(horizontal = horizontalPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelProvider(option),
                    style = textStyle,
                    color = if (isSelected) colors.onSurface else colors.onSurfaceMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Filter chip row used on History ("Level", "Power", "Temperature").
 */
@Composable
fun <T> FilterChipRow(
    options: List<T>,
    selectedOption: T,
    onOptionSelected: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val isSelected = option == selectedOption
            Surface(
                onClick = { onOptionSelected(option) },
                modifier = Modifier.defaultMinSize(minHeight = 32.dp),
                shape = CellSenseTheme.shapes.chip,
                color = if (isSelected) colors.surfaceRaised else Color.Transparent,
                border = BorderStroke(1.dp, colors.outline),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = labelProvider(option),
                        style = if (isSelected) CellSenseTheme.typography.unitStrong else CellSenseTheme.typography.unit,
                        color = if (isSelected) colors.onSurface else colors.onSurfaceMuted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Material 3 Expressive segmented pill group matching the Stitch detail screens:
 * - Active pill uses a full CircleShape (`surfaceRaised`, no outline).
 * - Inactive outer pills use half-pill outer corners + 12.dp inner corners (`outline` border).
 * - Inactive inner pills use 12.dp corners (`outline` border).
 */
@Composable
fun <T> ExpressiveSegmentedPillRow(
    options: List<T>,
    selectedOption: T,
    onOptionSelected: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selectedOption
            val shape: Shape = when {
                isSelected -> CircleShape
                index == 0 -> RoundedCornerShape(
                    topStart = 50.dp,
                    bottomStart = 50.dp,
                    topEnd = 12.dp,
                    bottomEnd = 12.dp,
                )
                index == options.lastIndex -> RoundedCornerShape(
                    topStart = 12.dp,
                    bottomStart = 12.dp,
                    topEnd = 50.dp,
                    bottomEnd = 50.dp,
                )
                else -> RoundedCornerShape(12.dp)
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(shape)
                    .background(if (isSelected) colors.surfaceRaised else Color.Transparent)
                    .then(
                        if (isSelected) {
                            Modifier
                        } else {
                            Modifier.border(1.dp, colors.outline, shape)
                        },
                    )
                    .clickable(
                        role = Role.RadioButton,
                        onClick = { onOptionSelected(option) },
                    )
                    .semantics {
                        selected = isSelected
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelProvider(option),
                    style = if (isSelected) CellSenseTheme.typography.unitStrong else CellSenseTheme.typography.unit,
                    color = if (isSelected) colors.onSurface else colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
@Composable
private fun ExpressivePillRowPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        ExpressiveSegmentedPillRow(
            options = listOf("1m", "10m", "1h", "6h"),
            selectedOption = "10m",
            onOptionSelected = {},
            labelProvider = { it },
        )
    }
}
