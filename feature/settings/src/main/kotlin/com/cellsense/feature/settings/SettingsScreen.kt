package com.cellsense.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.LabOutlineDivider
import com.cellsense.core.designsystem.components.SegmentedPillBar
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.CurrentPolarityMode
import com.cellsense.core.model.CurrentScaleMode
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.UserPreferences
import com.cellsense.core.ui.accessibility.sectionHeading
import com.cellsense.core.ui.format.TelemetryFormatters
import com.cellsense.core.ui.R as UiR

@Composable
fun SettingsRoute(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val clearedMessage = stringResource(UiR.string.settings_clear_done)
    val colors = CellSenseTheme.colors

    LaunchedEffect(Unit) {
        viewModel.uiEvent.collect { event ->
            when (event) {
                SettingsEvent.ChargeHistoryCleared -> snackbarHostState.showSnackbar(clearedMessage)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        SettingsScreen(
            state = state,
            onSelectLanguage = viewModel::selectLanguage,
            onSelectTemperatureUnit = viewModel::selectTemperatureUnit,
            onSelectTheme = viewModel::selectTheme,
            onToggleBackgroundMonitor = viewModel::toggleBackgroundMonitor,
            onSetDesignCapacityOverride = viewModel::setDesignCapacityOverride,
            onSelectDualCellMultiplier = viewModel::selectDualCellMultiplier,
            onSelectCurrentScaleMode = viewModel::selectCurrentScaleMode,
            onSelectCurrentPolarityMode = viewModel::selectCurrentPolarityMode,
            onClearChargeHistory = viewModel::clearChargeHistory,
        )
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = colors.surfaceRaised,
                contentColor = colors.onSurface,
            )
        }
    }
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectTemperatureUnit: (TemperatureUnit) -> Unit,
    onSelectTheme: (ThemePreference) -> Unit,
    onToggleBackgroundMonitor: (Boolean) -> Unit,
    onSetDesignCapacityOverride: (Int?) -> Unit,
    onSelectDualCellMultiplier: (Int) -> Unit,
    onSelectCurrentScaleMode: (CurrentScaleMode) -> Unit,
    onSelectCurrentPolarityMode: (CurrentPolarityMode) -> Unit,
    onClearChargeHistory: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing
    val prefs = state.preferences
    val scrollState = rememberScrollState()
    var showCapacityDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    val langLabels = mapOf(
        AppLanguage.INDONESIAN to stringResource(UiR.string.settings_lang_id),
        AppLanguage.ENGLISH to stringResource(UiR.string.settings_lang_en),
    )
    val unitLabels = mapOf(
        TemperatureUnit.CELSIUS to stringResource(UiR.string.settings_unit_c),
        TemperatureUnit.FAHRENHEIT to stringResource(UiR.string.settings_unit_f),
    )
    val themeLabels = mapOf(
        ThemePreference.SYSTEM to stringResource(UiR.string.settings_theme_system),
        ThemePreference.DARK to stringResource(UiR.string.settings_theme_dark),
        ThemePreference.LIGHT to stringResource(UiR.string.settings_theme_light),
    )
    val dualCellLabels = mapOf(
        1 to stringResource(UiR.string.settings_dual_cell_1x),
        2 to stringResource(UiR.string.settings_dual_cell_2x),
    )
    val scaleLabels = mapOf(
        CurrentScaleMode.AUTO to stringResource(UiR.string.settings_scale_auto),
        CurrentScaleMode.MICROAMPS to stringResource(UiR.string.settings_scale_ua),
        CurrentScaleMode.MILLIAMPS to stringResource(UiR.string.settings_scale_ma),
    )
    val polarityLabels = mapOf(
        CurrentPolarityMode.AUTO to stringResource(UiR.string.settings_scale_auto),
        CurrentPolarityMode.STANDARD to stringResource(UiR.string.settings_polarity_standard),
        CurrentPolarityMode.INVERTED to stringResource(UiR.string.settings_polarity_inverted),
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .verticalScroll(scrollState)
            .padding(horizontal = spacing.screenMargin)
            .padding(bottom = 28.dp),
    ) {
        Text(
            text = stringResource(UiR.string.settings_title),
            style = CellSenseTheme.typography.screenTitle,
            color = colors.onSurface,
            modifier = Modifier
                .padding(top = 20.dp, bottom = 12.dp)
                .sectionHeading(),
        )

        // App Language
        SettingsControlRow(
            title = stringResource(UiR.string.settings_language),
            caption = stringResource(UiR.string.settings_language_caption),
        ) {
            SegmentedPillBar(
                options = AppLanguage.entries,
                selectedOption = prefs.language,
                onOptionSelected = onSelectLanguage,
                labelProvider = { langLabels[it] ?: it.tag },
                horizontalPadding = 10.dp,
                compactText = true,
            )
        }
        LabOutlineDivider()

        // Temperature Unit
        SettingsControlRow(
            title = stringResource(UiR.string.settings_temp_unit),
            caption = stringResource(UiR.string.settings_temp_caption),
        ) {
            SegmentedPillBar(
                options = TemperatureUnit.entries,
                selectedOption = prefs.temperatureUnit,
                onOptionSelected = onSelectTemperatureUnit,
                labelProvider = { unitLabels[it] ?: it.name },
                horizontalPadding = 16.dp,
            )
        }
        LabOutlineDivider()

        // Theme
        SettingsControlRow(
            title = stringResource(UiR.string.settings_theme),
            caption = stringResource(UiR.string.settings_theme_caption),
        ) {
            SegmentedPillBar(
                options = ThemePreference.entries,
                selectedOption = prefs.theme,
                onOptionSelected = onSelectTheme,
                labelProvider = { themeLabels[it] ?: it.name },
                horizontalPadding = 10.dp,
                compactText = true,
            )
        }
        LabOutlineDivider()

        // Background Telemetry Monitor
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(UiR.string.settings_monitor_title),
                    style = CellSenseTheme.typography.body,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = prefs.isBackgroundMonitorEnabled,
                    onCheckedChange = onToggleBackgroundMonitor,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.background,
                        checkedTrackColor = colors.positive,
                        uncheckedThumbColor = colors.onSurfaceMuted,
                        uncheckedTrackColor = colors.surface,
                        uncheckedBorderColor = colors.outline,
                    ),
                )
            }
            Text(
                text = stringResource(UiR.string.settings_monitor_caption),
                style = CellSenseTheme.typography.label,
                color = colors.onSurfaceMuted,
            )
        }
        LabOutlineDivider()

        // Hardware Calibration Section
        Text(
            text = stringResource(UiR.string.settings_calibration_section),
            style = CellSenseTheme.typography.sectionTitle,
            color = colors.onSurface,
            modifier = Modifier
                .padding(top = 24.dp, bottom = 4.dp)
                .sectionHeading(),
        )

        // Design Capacity Row (Tap to Edit)
        val capacityValueText = if (prefs.calibration.designCapacityOverrideMah != null) {
            TelemetryFormatters.formatCapacityMah(prefs.calibration.effectiveDesignCapacityMah)
        } else {
            stringResource(UiR.string.settings_design_capacity_auto, prefs.calibration.detectedDesignCapacityMah)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchTarget)
                .clickable { showCapacityDialog = true }
                .padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(UiR.string.settings_design_capacity),
                    style = CellSenseTheme.typography.body,
                    color = colors.onSurface,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = capacityValueText,
                        style = CellSenseTheme.typography.metricCompact,
                        color = colors.discharge,
                    )
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = null,
                        tint = colors.onSurfaceMuted,
                    )
                }
            }
            Text(
                text = stringResource(UiR.string.settings_design_capacity_caption),
                style = CellSenseTheme.typography.label,
                color = colors.onSurfaceMuted,
            )
        }
        LabOutlineDivider()

        // Dual-cell multiplier
        SettingsControlRow(
            title = stringResource(UiR.string.settings_dual_cell),
            caption = stringResource(UiR.string.settings_dual_cell_caption),
        ) {
            SegmentedPillBar(
                options = listOf(1, 2),
                selectedOption = prefs.calibration.dualCellMultiplier,
                onOptionSelected = onSelectDualCellMultiplier,
                labelProvider = { dualCellLabels[it] ?: "${it}x" },
                horizontalPadding = 12.dp,
                compactText = true,
            )
        }
        LabOutlineDivider()

        // Current scale mode
        SettingsControlRow(
            title = stringResource(UiR.string.settings_current_scale),
            caption = stringResource(UiR.string.settings_current_scale_caption),
        ) {
            SegmentedPillBar(
                options = CurrentScaleMode.entries,
                selectedOption = prefs.calibration.currentScaleMode,
                onOptionSelected = onSelectCurrentScaleMode,
                labelProvider = { scaleLabels[it] ?: it.name },
                horizontalPadding = 10.dp,
                compactText = true,
            )
        }
        LabOutlineDivider()

        // Current polarity mode
        SettingsControlRow(
            title = stringResource(UiR.string.settings_current_polarity),
            caption = stringResource(UiR.string.settings_current_polarity_caption),
        ) {
            SegmentedPillBar(
                options = CurrentPolarityMode.entries,
                selectedOption = prefs.calibration.currentPolarityMode,
                onOptionSelected = onSelectCurrentPolarityMode,
                labelProvider = { polarityLabels[it] ?: it.name },
                horizontalPadding = 10.dp,
                compactText = true,
            )
        }
        LabOutlineDivider()

        // History & Data Section
        Text(
            text = stringResource(UiR.string.settings_data_section),
            style = CellSenseTheme.typography.sectionTitle,
            color = colors.onSurface,
            modifier = Modifier
                .padding(top = 24.dp, bottom = 4.dp)
                .sectionHeading(),
        )

        val hasChargeSessions = state.chargeSessionCount > 0
        val countBadgeText = if (hasChargeSessions) {
            stringResource(UiR.string.settings_clear_charge_history_count, state.chargeSessionCount)
        } else {
            stringResource(UiR.string.settings_clear_charge_history_empty)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spacing.touchTarget)
                .clickable(enabled = hasChargeSessions) { showClearHistoryDialog = true }
                .padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(UiR.string.settings_clear_charge_history),
                    style = CellSenseTheme.typography.body,
                    color = if (hasChargeSessions) colors.negative else colors.onSurfaceMuted,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = countBadgeText,
                        style = CellSenseTheme.typography.label,
                        color = colors.onSurfaceMuted,
                    )
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = if (hasChargeSessions) colors.negative else colors.onSurfaceMuted,
                    )
                }
            }
            Text(
                text = stringResource(UiR.string.settings_clear_charge_history_caption),
                style = CellSenseTheme.typography.label,
                color = colors.onSurfaceMuted,
            )
        }
        LabOutlineDivider()

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = stringResource(UiR.string.settings_version_footer, state.versionName),
            style = CellSenseTheme.typography.label,
            color = colors.onSurfaceMuted,
        )
    }

    if (showCapacityDialog) {
        DesignCapacityDialog(
            currentMah = prefs.calibration.effectiveDesignCapacityMah,
            hasOverride = prefs.calibration.designCapacityOverrideMah != null,
            onDismiss = { showCapacityDialog = false },
            onSave = { mah ->
                onSetDesignCapacityOverride(mah)
                showCapacityDialog = false
            },
            onResetAuto = {
                onSetDesignCapacityOverride(null)
                showCapacityDialog = false
            },
        )
    }

    if (showClearHistoryDialog) {
        ClearChargeHistoryDialog(
            onDismiss = { showClearHistoryDialog = false },
            onConfirm = {
                showClearHistoryDialog = false
                onClearChargeHistory()
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsControlRow(
    title: String,
    caption: String,
    control: @Composable () -> Unit,
) {
    val colors = CellSenseTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = CellSenseTheme.typography.body,
                color = colors.onSurface,
            )
            control()
        }
        Text(
            text = caption,
            style = CellSenseTheme.typography.label,
            color = colors.onSurfaceMuted,
        )
    }
}

@Composable
private fun DesignCapacityDialog(
    currentMah: Int,
    hasOverride: Boolean,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
    onResetAuto: () -> Unit,
) {
    val colors = CellSenseTheme.colors
    var input by remember(currentMah) { mutableStateOf(currentMah.toString()) }
    val parsed = input.toIntOrNull()?.takeIf { it in 500..20_000 }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.onSurface,
        textContentColor = colors.onSurfaceMuted,
        title = {
            Text(
                text = stringResource(UiR.string.settings_design_capacity),
                style = CellSenseTheme.typography.sectionTitle,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(UiR.string.settings_design_capacity_caption),
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { next ->
                        if (next.length <= 5 && next.all { it.isDigit() }) {
                            input = next
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    suffix = { Text("mAh") },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { parsed?.let(onSave) },
                enabled = parsed != null,
            ) {
                Text(
                    text = stringResource(UiR.string.action_save),
                    color = if (parsed != null) colors.charge else colors.onSurfaceMuted,
                )
            }
        },
        dismissButton = {
            Row {
                if (hasOverride) {
                    TextButton(onClick = onResetAuto) {
                        Text(
                            text = stringResource(UiR.string.action_reset_auto),
                            color = colors.discharge,
                        )
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(
                        text = stringResource(UiR.string.action_cancel),
                        color = colors.onSurfaceMuted,
                    )
                }
            }
        },
    )
}

@Composable
private fun ClearChargeHistoryDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = CellSenseTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.onSurface,
        textContentColor = colors.onSurfaceMuted,
        title = {
            Text(
                text = stringResource(UiR.string.settings_clear_confirm_title),
                style = CellSenseTheme.typography.sectionTitle,
            )
        },
        text = {
            Text(
                text = stringResource(UiR.string.settings_clear_confirm_body),
                style = CellSenseTheme.typography.body,
                color = colors.onSurfaceMuted,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(UiR.string.settings_clear_confirm_action),
                    color = colors.negative,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(UiR.string.action_cancel),
                    color = colors.onSurfaceMuted,
                )
            }
        },
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
@Composable
private fun SettingsScreenPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        SettingsScreen(
            state = SettingsUiState(preferences = UserPreferences()),
            onSelectLanguage = {},
            onSelectTemperatureUnit = {},
            onSelectTheme = {},
            onToggleBackgroundMonitor = {},
            onSetDesignCapacityOverride = {},
            onSelectDualCellMultiplier = {},
            onSelectCurrentScaleMode = {},
            onSelectCurrentPolarityMode = {},
        )
    }
}
