package com.cellsense.feature.metrics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cellsense.core.designsystem.components.ExpressiveSegmentedPillRow
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.model.TimeRange
import com.cellsense.core.ui.R as UiR

/**
 * Shared hero readout + optional scrubbing reset action used across all live metric detail screens.
 */
@Composable
internal fun MetricHeroHeader(
    valueText: String,
    unitText: String,
    valueColor: Color,
    secondaryText: String,
    isScrubbing: Boolean,
    onResetScrub: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color = valueColor,
    trailingAction: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = CellSenseTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = leadingIconTint,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = valueText,
                        style = CellSenseTheme.typography.readoutNumeral,
                        color = valueColor,
                    )
                    Text(
                        text = unitText,
                        style = CellSenseTheme.typography.unitStrong,
                        color = colors.onSurfaceMuted,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
            Text(
                text = secondaryText,
                style = CellSenseTheme.typography.body,
                color = colors.onSurfaceMuted,
                modifier = if (leadingIcon != null) Modifier.padding(start = 24.dp) else Modifier,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isScrubbing) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 32.dp)
                        .clip(CellSenseTheme.shapes.chip)
                        .background(colors.surfaceRaised)
                        .border(1.dp, colors.outline, CellSenseTheme.shapes.chip)
                        .clickable(onClick = onResetScrub)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(UiR.string.action_live_reset),
                        style = CellSenseTheme.typography.labelStrong,
                        color = valueColor,
                    )
                    Text(
                        text = "×",
                        style = CellSenseTheme.typography.labelStrong,
                        color = colors.onSurfaceMuted,
                    )
                }
            }
            if (trailingAction != null) {
                trailingAction()
            }
        }
    }
}

@Composable
internal fun MetricTimeRangeSelector(
    selectedRange: TimeRange,
    onSelectRange: (TimeRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rangeLabels = mapOf(
        TimeRange.ONE_MIN to stringResource(UiR.string.range_1m),
        TimeRange.TEN_MIN to stringResource(UiR.string.range_10m),
        TimeRange.ONE_HOUR to stringResource(UiR.string.range_1h),
        TimeRange.SIX_HOURS to stringResource(UiR.string.range_6h),
    )
    ExpressiveSegmentedPillRow(
        options = TimeRange.entries,
        selectedOption = selectedRange,
        onOptionSelected = onSelectRange,
        labelProvider = { rangeLabels[it] ?: it.label },
        modifier = modifier,
    )
}
