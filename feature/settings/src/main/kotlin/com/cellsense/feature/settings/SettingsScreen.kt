package com.cellsense.feature.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.LabKeyValueRow
import com.cellsense.core.designsystem.components.LabOutlineDivider
import com.cellsense.core.designsystem.components.LabStatusChip
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.components.SegmentedPillBar
import com.cellsense.core.designsystem.icons.CellSenseIcons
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
import com.cellsense.core.ui.system.SystemPermissionNavigator
import com.cellsense.core.ui.R as UiR

@Composable
fun SettingsRoute(
    modifier: Modifier = Modifier,
    onLanguageSelectedOverride: ((AppLanguage) -> Unit)? = null,
    onThemeSelectedOverride: ((ThemePreference) -> Unit)? = null,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val clearedMessage = stringResource(UiR.string.settings_clear_done)
    val colors = CellSenseTheme.colors
    val context = LocalContext.current
    val resolvedVersionName = remember(context) { resolveAppVersionName(context) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.refreshPermissions()
        if (!granted) {
            SystemPermissionNavigator.openNotificationSettings(context)
        }
    }

    LaunchedEffect(state.pendingClearedMessage) {
        if (state.pendingClearedMessage) {
            snackbarHostState.showSnackbar(clearedMessage)
            viewModel.consumeClearedMessage()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        SettingsScreen(
            state = state,
            onSelectLanguage = onLanguageSelectedOverride ?: viewModel::selectLanguage,
            onSelectTemperatureUnit = viewModel::selectTemperatureUnit,
            onSelectTheme = onThemeSelectedOverride ?: viewModel::selectTheme,
            onToggleBackgroundMonitor = viewModel::toggleBackgroundMonitor,
            onSetDesignCapacityOverride = viewModel::setDesignCapacityOverride,
            onSelectDualCellMultiplier = viewModel::selectDualCellMultiplier,
            onSelectCurrentScaleMode = viewModel::selectCurrentScaleMode,
            onSelectCurrentPolarityMode = viewModel::selectCurrentPolarityMode,
            onClearChargeHistory = viewModel::clearChargeHistory,
            onRefreshPermissions = viewModel::refreshPermissions,
            onUsageAccessClick = { SystemPermissionNavigator.openUsageAccessSettings(context) },
            onBatteryOptimizationClick = {
                SystemPermissionNavigator.openBatteryOptimizationSettings(
                    context = context,
                    currentlyIgnoring = state.isIgnoringBatteryOptimizations,
                )
            },
            onNotificationPermissionClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !state.hasNotificationPermission) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    SystemPermissionNavigator.openNotificationSettings(context)
                }
            },
            versionName = resolvedVersionName,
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
    onRefreshPermissions: () -> Unit = {},
    onUsageAccessClick: (() -> Unit)? = null,
    onBatteryOptimizationClick: (() -> Unit)? = null,
    onNotificationPermissionClick: (() -> Unit)? = null,
    hasUsagePermissionOverride: Boolean? = null,
    isIgnoringBatteryOptOverride: Boolean? = null,
    hasNotificationPermissionOverride: Boolean? = null,
    versionName: String = "1.0.0",
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing
    val prefs = state.preferences
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var showCapacityDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    val usageGranted = hasUsagePermissionOverride ?: state.hasUsagePermission
    val batteryOptIgnored = isIgnoringBatteryOptOverride ?: state.isIgnoringBatteryOptimizations
    val notificationGranted = hasNotificationPermissionOverride ?: state.hasNotificationPermission

    DisposableEffect(lifecycleOwner, onRefreshPermissions) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
            .padding(top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(spacing.sectionGap),
    ) {
        // Unified Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(UiR.string.settings_title),
                style = CellSenseTheme.typography.screenTitle,
                color = colors.onSurface,
                modifier = Modifier.sectionHeading(),
            )
            LabStatusChip(
                text = stringResource(
                    if (prefs.isBackgroundMonitorEnabled) {
                        UiR.string.settings_monitor_active
                    } else {
                        UiR.string.settings_monitor_paused
                    },
                ),
                accentColor = if (prefs.isBackgroundMonitorEnabled) colors.positive else colors.onSurfaceMuted,
            )
        }

        // Section 1: Display & Language
        SettingsSectionGroup(title = stringResource(UiR.string.settings_section_display)) {
            SettingsStackedControlRow(
                title = stringResource(UiR.string.settings_language),
                caption = stringResource(UiR.string.settings_language_caption),
            ) {
                SegmentedPillBar(
                    options = AppLanguage.entries,
                    selectedOption = prefs.language,
                    onOptionSelected = onSelectLanguage,
                    labelProvider = { langLabels[it] ?: it.tag },
                    fillWidth = true,
                    compactText = true,
                )
            }
            LabOutlineDivider()
            SettingsInlineControlRow(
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
            SettingsStackedControlRow(
                title = stringResource(UiR.string.settings_theme),
                caption = stringResource(UiR.string.settings_theme_caption),
            ) {
                SegmentedPillBar(
                    options = ThemePreference.entries,
                    selectedOption = prefs.theme,
                    onOptionSelected = onSelectTheme,
                    labelProvider = { themeLabels[it] ?: it.name },
                    fillWidth = true,
                    compactText = true,
                )
            }
        }

        // Section 2: Telemetry & Access
        SettingsSectionGroup(title = stringResource(UiR.string.settings_section_telemetry)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(UiR.string.settings_monitor_title),
                        style = CellSenseTheme.typography.bodyStrong,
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
                            uncheckedTrackColor = colors.surfaceRaised,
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
            LabKeyValueRow(
                label = stringResource(UiR.string.settings_usage_access_title),
                value = stringResource(
                    if (usageGranted) {
                        UiR.string.settings_usage_access_granted
                    } else {
                        UiR.string.settings_usage_access_required
                    },
                ),
                valueColor = if (usageGranted) colors.positive else colors.discharge,
                caption = stringResource(UiR.string.settings_usage_access_caption),
                trailingIcon = CellSenseIcons.AutoMirrored.Outlined.KeyboardArrowRight,
                onClick = {
                    onUsageAccessClick?.invoke() ?: SystemPermissionNavigator.openUsageAccessSettings(context)
                },
            )
            LabOutlineDivider()
            LabKeyValueRow(
                label = stringResource(UiR.string.settings_battery_opt_title),
                value = stringResource(
                    if (batteryOptIgnored) {
                        UiR.string.settings_battery_opt_unrestricted
                    } else {
                        UiR.string.settings_battery_opt_restricted
                    },
                ),
                valueColor = if (batteryOptIgnored) colors.positive else colors.discharge,
                caption = stringResource(UiR.string.settings_battery_opt_caption),
                trailingIcon = CellSenseIcons.AutoMirrored.Outlined.KeyboardArrowRight,
                onClick = {
                    onBatteryOptimizationClick?.invoke()
                        ?: SystemPermissionNavigator.openBatteryOptimizationSettings(
                            context = context,
                            currentlyIgnoring = batteryOptIgnored,
                        )
                },
            )
            LabOutlineDivider()
            LabKeyValueRow(
                label = stringResource(UiR.string.settings_notification_permission_title),
                value = stringResource(
                    if (notificationGranted) {
                        UiR.string.settings_notification_permission_granted
                    } else {
                        UiR.string.settings_notification_permission_required
                    },
                ),
                valueColor = if (notificationGranted) colors.positive else colors.discharge,
                caption = stringResource(UiR.string.settings_notification_permission_caption),
                trailingIcon = CellSenseIcons.AutoMirrored.Outlined.KeyboardArrowRight,
                onClick = {
                    onNotificationPermissionClick?.invoke()
                        ?: SystemPermissionNavigator.openNotificationSettings(context)
                },
            )
        }

        // Section 3: Hardware Calibration
        SettingsSectionGroup(title = stringResource(UiR.string.settings_calibration_section)) {
            val overrideMah = prefs.calibration.designCapacityOverrideMah
            val detectedMah = prefs.calibration.detectedDesignCapacityMah
            val capacityValueText = when {
                overrideMah != null -> TelemetryFormatters.formatCapacityMah(overrideMah)
                detectedMah != null -> stringResource(UiR.string.settings_design_capacity_auto, detectedMah)
                else -> stringResource(UiR.string.settings_design_capacity_unknown)
            }
            LabKeyValueRow(
                label = stringResource(UiR.string.settings_design_capacity),
                value = capacityValueText,
                valueColor = colors.discharge,
                caption = stringResource(UiR.string.settings_design_capacity_caption),
                trailingIcon = CellSenseIcons.Outlined.Edit,
                onClick = { showCapacityDialog = true },
            )
            LabOutlineDivider()
            SettingsInlineControlRow(
                title = stringResource(UiR.string.settings_dual_cell),
                caption = stringResource(UiR.string.settings_dual_cell_caption),
            ) {
                SegmentedPillBar(
                    options = listOf(1, 2),
                    selectedOption = prefs.calibration.dualCellMultiplier,
                    onOptionSelected = onSelectDualCellMultiplier,
                    labelProvider = { dualCellLabels[it] ?: "${it}x" },
                    horizontalPadding = 14.dp,
                    compactText = true,
                )
            }
            LabOutlineDivider()
            SettingsStackedControlRow(
                title = stringResource(UiR.string.settings_current_scale),
                caption = stringResource(UiR.string.settings_current_scale_caption),
            ) {
                SegmentedPillBar(
                    options = CurrentScaleMode.entries,
                    selectedOption = prefs.calibration.currentScaleMode,
                    onOptionSelected = onSelectCurrentScaleMode,
                    labelProvider = { scaleLabels[it] ?: it.name },
                    fillWidth = true,
                    compactText = true,
                )
            }
            LabOutlineDivider()
            SettingsStackedControlRow(
                title = stringResource(UiR.string.settings_current_polarity),
                caption = stringResource(UiR.string.settings_current_polarity_caption),
            ) {
                SegmentedPillBar(
                    options = CurrentPolarityMode.entries,
                    selectedOption = prefs.calibration.currentPolarityMode,
                    onOptionSelected = onSelectCurrentPolarityMode,
                    labelProvider = { polarityLabels[it] ?: it.name },
                    fillWidth = true,
                    compactText = true,
                )
            }
        }

        // Section 4: Data & About
        val hasChargeSessions = state.chargeSessionCount > 0
        val countBadgeText = if (hasChargeSessions) {
            stringResource(UiR.string.settings_clear_charge_history_count, state.chargeSessionCount)
        } else {
            stringResource(UiR.string.settings_clear_charge_history_empty)
        }
        SettingsSectionGroup(title = stringResource(UiR.string.settings_data_section)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = spacing.touchTarget)
                    .clickable(enabled = hasChargeSessions) { showClearHistoryDialog = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(UiR.string.settings_clear_charge_history),
                        style = CellSenseTheme.typography.bodyStrong,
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
                            imageVector = CellSenseIcons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = if (hasChargeSessions) colors.negative else colors.onSurfaceMuted,
                            modifier = Modifier.size(18.dp),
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
            LabKeyValueRow(
                label = stringResource(UiR.string.app_title),
                value = "v$versionName",
            )
        }
    }

    if (showCapacityDialog) {
        DesignCapacityDialog(
            currentMah = prefs.calibration.resolvedDesignCapacityMah,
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

@Composable
private fun SettingsSectionGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = CellSenseTheme.typography.sectionTitle,
            color = CellSenseTheme.colors.onSurface,
            modifier = Modifier.sectionHeading(),
        )
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = 0.dp,
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsInlineControlRow(
    title: String,
    caption: String,
    control: @Composable () -> Unit,
) {
    val colors = CellSenseTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = CellSenseTheme.typography.bodyStrong,
                color = colors.onSurface,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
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
private fun SettingsStackedControlRow(
    title: String,
    caption: String,
    control: @Composable () -> Unit,
) {
    val colors = CellSenseTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = CellSenseTheme.typography.bodyStrong,
                color = colors.onSurface,
            )
            Text(
                text = caption,
                style = CellSenseTheme.typography.label,
                color = colors.onSurfaceMuted,
            )
        }
        control()
    }
}

@Composable
private fun DesignCapacityDialog(
    currentMah: Int?,
    hasOverride: Boolean,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
    onResetAuto: () -> Unit,
) {
    val colors = CellSenseTheme.colors
    var input by remember(currentMah) { mutableStateOf(currentMah?.toString().orEmpty()) }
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
                    placeholder = { Text(stringResource(UiR.string.settings_design_capacity_hint)) },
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

@Suppress("DEPRECATION")
private fun resolveAppVersionName(context: Context): String = runCatching {
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.PackageInfoFlags.of(0L),
        )
    } else {
        context.packageManager.getPackageInfo(context.packageName, 0)
    }
    info.versionName?.takeIf { it.isNotBlank() } ?: "1.0.0"
}.getOrDefault("1.0.0")

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14)
@Composable
private fun SettingsScreenPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        SettingsScreen(
            state = SettingsUiState(preferences = UserPreferences(), chargeSessionCount = 4),
            hasUsagePermissionOverride = true,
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
