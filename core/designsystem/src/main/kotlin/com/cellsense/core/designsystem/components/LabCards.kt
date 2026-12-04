package com.cellsense.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode

@Composable
fun LabSurfaceCard(
    modifier: Modifier = Modifier,
    showBorder: Boolean = true,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CellSenseTheme.colors
    val shape = CellSenseTheme.shapes.panel
    val border = if (showBorder) BorderStroke(CellSenseTheme.spacing.divider, colors.outline) else null

    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = colors.surface,
            border = border,
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content,
            )
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = colors.surface,
            border = border,
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content,
            )
        }
    }
}

@Composable
fun LabIconBadge(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CellSenseTheme.shapes.tile)
            .background(tint.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun LabStatusChip(
    text: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    showDot: Boolean = leadingIcon == null,
) {
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(CellSenseTheme.shapes.chip)
            .background(accentColor.copy(alpha = 0.10f))
            .border(1.dp, accentColor.copy(alpha = 0.35f), CellSenseTheme.shapes.chip)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(14.dp),
            )
        } else if (showDot) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
        }
        Text(
            text = text,
            style = CellSenseTheme.typography.label,
            color = accentColor,
            maxLines = 1,
        )
    }
}

@Composable
fun LabHeaderChip(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 36.dp),
        shape = CellSenseTheme.shapes.chip,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = accessibilityLabel,
                tint = colors.onSurfaceMuted,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = text,
                style = CellSenseTheme.typography.unit,
                color = colors.onSurface,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun LabBannerCard(
    text: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    isMultiline: Boolean = false,
) {
    val colors = CellSenseTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CellSenseTheme.shapes.panel)
            .background(accentColor.copy(alpha = if (colors.isDark) 0.15f else 0.10f))
            .border(1.dp, accentColor.copy(alpha = 0.25f), CellSenseTheme.shapes.panel)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = if (isMultiline) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier
                .padding(top = if (isMultiline) 2.dp else 0.dp)
                .size(20.dp),
        )
        Text(
            text = text,
            style = if (isMultiline) CellSenseTheme.typography.body else CellSenseTheme.typography.bodyStrong,
            color = colors.onSurface,
        )
    }
}

@Immutable
data class LabStatColumn(
    val label: String,
    val value: String,
    val valueColor: Color? = null,
)

@Composable
fun LabStatSummaryCard(
    columns: List<LabStatColumn>,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CellSenseTheme.shapes.panel,
        color = colors.surface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            columns.forEachIndexed { index, column ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = column.label,
                        style = CellSenseTheme.typography.label,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = column.value,
                        style = CellSenseTheme.typography.metricCompact,
                        color = column.valueColor ?: colors.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
                if (index < columns.lastIndex) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(colors.outline),
                    )
                }
            }
        }
    }
}

@Composable
fun LabKeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    isTitleRow: Boolean = false,
) {
    val colors = CellSenseTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = if (isTitleRow) CellSenseTheme.typography.sectionTitle else CellSenseTheme.typography.body,
            color = if (isTitleRow) colors.onSurface else colors.onSurfaceMuted,
        )
        Text(
            text = value,
            style = if (isTitleRow) CellSenseTheme.typography.body else CellSenseTheme.typography.metricCompact,
            color = if (isTitleRow) colors.onSurfaceMuted else colors.onSurface,
        )
    }
}

@Composable
fun LabOutlineDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = CellSenseTheme.spacing.divider,
        color = CellSenseTheme.colors.outline,
    )
}

@Composable
fun LabDetailTopBar(
    title: String,
    onBackClick: () -> Unit,
    backContentDescription: String,
    modifier: Modifier = Modifier,
    trailingAction: @Composable (RowScope.() -> Unit)? = null,
) {
    val colors = CellSenseTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.size(CellSenseTheme.spacing.touchTarget),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = backContentDescription,
                    tint = colors.onSurface,
                )
            }
            Text(
                text = title,
                style = CellSenseTheme.typography.screenTitle,
                color = colors.onSurface,
                modifier = Modifier.semantics { heading() },
            )
        }
        if (trailingAction != null) {
            Row(content = trailingAction)
        }
    }
}

@Composable
fun LabEducationalCard(
    body: String,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    val colors = CellSenseTheme.colors
    LabSurfaceCard(
        modifier = modifier.fillMaxWidth(),
        showBorder = false,
        contentPadding = 16.dp,
    ) {
        if (title != null) {
            Text(
                text = title,
                style = CellSenseTheme.typography.sectionTitle,
                color = colors.onSurface,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        Text(
            text = body,
            style = CellSenseTheme.typography.body,
            color = colors.onSurfaceMuted,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
@Composable
private fun LabStatSummaryCardPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        LabStatSummaryCard(
            columns = listOf(
                LabStatColumn("Average", "4,052 mV"),
                LabStatColumn("Minimum", "3,980 mV"),
                LabStatColumn("Maximum", "4,110 mV"),
            ),
        )
    }
}
