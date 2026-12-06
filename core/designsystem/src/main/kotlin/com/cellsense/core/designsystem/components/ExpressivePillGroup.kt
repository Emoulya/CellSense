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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode

/**
 * Compact geometric segmented control wrapped in a hairline tile container.
 * Used for period selection ("7 days" | "1 month"), sorting, and Settings controls.
 */
@Composable
fun <T> SegmentedPillBar(
    options: List<T>,
    selectedOption: T,
    onOptionSelected: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
    pillHeight: Dp = 32.dp,
    horizontalPadding: Dp = 12.dp,
    compactText: Boolean = false,
    fillWidth: Boolean = false,
) {
    val colors = CellSenseTheme.colors
    val shapes = CellSenseTheme.shapes
    Row(
        modifier = modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .clip(shapes.tile)
            .background(colors.background.copy(alpha = if (colors.isDark) 0.55f else 0.7f))
            .border(1.dp, colors.outline, shapes.tile)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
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
                    .then(if (fillWidth) Modifier.weight(1f) else Modifier)
                    .height(pillHeight)
                    .clip(shapes.control)
                    .background(if (isSelected) colors.surfaceRaised else Color.Transparent)
                    .then(
                        if (isSelected) {
                            Modifier.border(1.dp, colors.outline, shapes.control)
                        } else {
                            Modifier
                        },
                    )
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
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Filter tab strip for metric switching (e.g. History "Level | Power | Temperature").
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
    val shapes = CellSenseTheme.shapes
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
                shape = shapes.control,
                color = if (isSelected) colors.surfaceRaised else Color.Transparent,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) colors.onSurfaceMuted.copy(alpha = 0.5f) else colors.outline,
                ),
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
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Equal-width geometric segmented row for time windows ("1m", "10m", "1h", "6h")
 * and mode switching ("Charging" | "Discharging").
 */
@Composable
fun <T> ExpressiveSegmentedPillRow(
    options: List<T>,
    selectedOption: T,
    onOptionSelected: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
) {
    SegmentedPillBar(
        options = options,
        selectedOption = selectedOption,
        onOptionSelected = onOptionSelected,
        labelProvider = labelProvider,
        modifier = modifier,
        pillHeight = 36.dp,
        horizontalPadding = 8.dp,
        fillWidth = true,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14)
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
