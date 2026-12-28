package com.cellsense.feature.widget.config

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.icons.CellSenseIcons
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.designsystem.theme.DarkCellSenseColors
import com.cellsense.core.designsystem.theme.LightCellSenseColors
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.UserPreferences
import com.cellsense.core.ui.R as UiR
import com.cellsense.core.ui.format.TelemetryFormatters
import com.cellsense.feature.widget.coordinator.WidgetUpdateCoordinator
import com.cellsense.feature.widget.data.WidgetPreferencesStore
import com.cellsense.feature.widget.data.WidgetStateBuilder
import com.cellsense.feature.widget.model.WidgetBackgroundStyle
import com.cellsense.feature.widget.model.WidgetDashboardFooterMode
import com.cellsense.feature.widget.model.WidgetInstanceConfig
import com.cellsense.feature.widget.model.WidgetThemeMode
import com.cellsense.feature.widget.receiverDefaultFooterMode
import com.cellsense.feature.widget.theme.WidgetThemeResolver
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class WidgetConfigActivity : ComponentActivity() {

    @Inject lateinit var widgetPreferencesStore: WidgetPreferencesStore
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var updateCoordinator: WidgetUpdateCoordinator

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setResult(RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)
        val defaultFooter = receiverDefaultFooterMode(info?.provider?.className)
        val is4x4 = info?.provider?.className?.contains("4x4") == true

        setContent {
            val prefs by settingsRepository.userPreferences.collectAsStateWithLifecycle(
                initialValue = UserPreferences(),
            )
            val appThemeMode = when (prefs.theme) {
                ThemePreference.DARK -> CellSenseThemeMode.DARK
                ThemePreference.LIGHT -> CellSenseThemeMode.LIGHT
                ThemePreference.SYSTEM -> CellSenseThemeMode.SYSTEM
            }

            var config by remember {
                mutableStateOf(
                    WidgetInstanceConfig(
                        themeMode = WidgetThemeMode.FOLLOW_APP,
                        backgroundStyle = WidgetBackgroundStyle.SOLID,
                        footerMode = defaultFooter,
                    ),
                )
            }
            val scope = rememberCoroutineScope()

            LaunchedEffect(appWidgetId) {
                val loaded = widgetPreferencesStore.getConfig(appWidgetId)
                config = loaded.copy(footerMode = loaded.footerMode ?: defaultFooter)
            }

            CellSenseTheme(themeMode = appThemeMode) {
                WidgetConfigScreen(
                    config = config,
                    appThemePreference = prefs.theme,
                    isDashboard4x4 = is4x4,
                    onConfigChange = { config = it },
                    onCancel = { finish() },
                    onApply = {
                        scope.launch {
                            widgetPreferencesStore.saveConfig(appWidgetId, config)
                            updateCoordinator.refreshSingleWidget(appWidgetId)
                            val resultValue = Intent().putExtra(
                                AppWidgetManager.EXTRA_APPWIDGET_ID,
                                appWidgetId,
                            )
                            setResult(RESULT_OK, resultValue)
                            finish()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun WidgetConfigScreen(
    config: WidgetInstanceConfig,
    appThemePreference: ThemePreference,
    isDashboard4x4: Boolean,
    onConfigChange: (WidgetInstanceConfig) -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
) {
    val colors = CellSenseTheme.colors
    val systemDark = isSystemInDarkTheme()
    val previewDark = WidgetThemeResolver.resolveIsDark(
        widgetThemeMode = config.themeMode,
        appThemePreference = appThemePreference,
        isSystemDark = systemDark,
    )
    val previewColors = if (previewDark) DarkCellSenseColors else LightCellSenseColors
    val previewState = remember(previewDark, config.footerMode) {
        WidgetStateBuilder.samplePreviewState(
            footerMode = config.footerMode ?: WidgetDashboardFooterMode.SESSIONS_AND_HEALTH,
            isDark = previewDark,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(UiR.string.widget_config_title),
                    style = CellSenseTheme.typography.screenTitle,
                    color = colors.onSurface,
                )
                Text(
                    text = stringResource(UiR.string.widget_config_subtitle),
                    style = CellSenseTheme.typography.body,
                    color = colors.onSurfaceMuted,
                )
            }

            // Live Preview Card over neutral wallpaper-like backdrop
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(UiR.string.widget_config_preview),
                    style = CellSenseTheme.typography.labelStrong,
                    color = colors.onSurfaceMuted,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (previewDark) colors.surfaceRaised else colors.outline)
                        .padding(16.dp),
                ) {
                    val cardAlpha = config.backgroundStyle.alpha
                    val tileAlpha = when (config.backgroundStyle) {
                        WidgetBackgroundStyle.SOLID -> 1f
                        WidgetBackgroundStyle.TRANSLUCENT -> 0.80f
                        WidgetBackgroundStyle.GLASS -> 0.56f
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(previewColors.surface.copy(alpha = cardAlpha))
                            .border(1.dp, previewColors.outline.copy(alpha = tileAlpha), RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = CellSenseIcons.Filled.Bolt,
                                contentDescription = null,
                                tint = previewColors.charge,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(UiR.string.app_title),
                                style = CellSenseTheme.typography.labelStrong,
                                color = previewColors.onSurface,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = stringResource(UiR.string.widget_status_live),
                                style = CellSenseTheme.typography.label,
                                color = previewColors.onSurfaceMuted,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Text(
                                text = "${previewState.levelPercent}%",
                                style = CellSenseTheme.typography.readoutNumeral,
                                color = previewColors.onSurface,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "${TelemetryFormatters.formatPowerWatts(previewState.powerWatts)} · ${TelemetryFormatters.formatTemperature(previewState.temperatureCelsius, previewState.temperatureUnit)}",
                                style = CellSenseTheme.typography.bodyStrong,
                                color = previewColors.charge,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp),
                        ) {
                            val segments = 16
                            val gap = 4.dp.toPx()
                            val segW = (size.width - gap * (segments - 1)) / segments
                            for (i in 0 until segments) {
                                val filled = i < 12
                                drawRoundRect(
                                    color = if (filled) previewColors.chargeFill else previewColors.outline,
                                    topLeft = Offset(i * (segW + gap), 0f),
                                    size = Size(segW, size.height),
                                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(previewColors.surfaceRaised.copy(alpha = tileAlpha))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = if (config.footerMode == WidgetDashboardFooterMode.APP_DRAIN && isDashboard4x4) {
                                    "${stringResource(UiR.string.widget_top_drain_today)}: Video · Browser · Messages"
                                } else {
                                    "${stringResource(UiR.string.widget_health_title)} 94% · 128 cycles"
                                },
                                style = CellSenseTheme.typography.label,
                                color = previewColors.onSurfaceMuted,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Theme selector
            ConfigSection(title = stringResource(UiR.string.widget_config_theme)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val items = listOf(
                        WidgetThemeMode.FOLLOW_APP to UiR.string.widget_config_theme_follow_app,
                        WidgetThemeMode.SYSTEM to UiR.string.widget_config_theme_system,
                        WidgetThemeMode.DARK to UiR.string.widget_config_theme_dark,
                        WidgetThemeMode.LIGHT to UiR.string.widget_config_theme_light,
                    )
                    items.forEach { (mode, labelRes) ->
                        ChoiceChip(
                            label = stringResource(labelRes),
                            selected = config.themeMode == mode,
                            onClick = { onConfigChange(config.copy(themeMode = mode)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Background opacity selector
            ConfigSection(title = stringResource(UiR.string.widget_config_background)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val styles = listOf(
                        WidgetBackgroundStyle.SOLID to UiR.string.widget_config_bg_solid,
                        WidgetBackgroundStyle.TRANSLUCENT to UiR.string.widget_config_bg_translucent,
                        WidgetBackgroundStyle.GLASS to UiR.string.widget_config_bg_glass,
                    )
                    styles.forEach { (style, labelRes) ->
                        ChoiceChip(
                            label = stringResource(labelRes),
                            selected = config.backgroundStyle == style,
                            onClick = { onConfigChange(config.copy(backgroundStyle = style)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // 4x4 Footer Mode selector
            if (isDashboard4x4) {
                ConfigSection(title = stringResource(UiR.string.widget_config_footer_mode)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FooterModeCard(
                            title = stringResource(UiR.string.widget_config_footer_health),
                            description = stringResource(UiR.string.widget_config_footer_health_desc),
                            selected = config.footerMode != WidgetDashboardFooterMode.APP_DRAIN,
                            onClick = {
                                onConfigChange(config.copy(footerMode = WidgetDashboardFooterMode.SESSIONS_AND_HEALTH))
                            },
                        )
                        FooterModeCard(
                            title = stringResource(UiR.string.widget_config_footer_usage),
                            description = stringResource(UiR.string.widget_config_footer_usage_desc),
                            selected = config.footerMode == WidgetDashboardFooterMode.APP_DRAIN,
                            onClick = {
                                onConfigChange(config.copy(footerMode = WidgetDashboardFooterMode.APP_DRAIN))
                            },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = CellSenseTheme.shapes.control,
            ) {
                Text(stringResource(UiR.string.action_cancel), color = colors.onSurface)
            }
            Button(
                onClick = onApply,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = CellSenseTheme.shapes.control,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.charge,
                    contentColor = colors.onCharge,
                ),
            ) {
                Text(stringResource(UiR.string.widget_config_apply))
            }
        }
    }
}

@Composable
private fun ConfigSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = CellSenseTheme.typography.sectionTitle,
            color = CellSenseTheme.colors.onSurface,
        )
        content()
    }
}

@Composable
private fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(CellSenseTheme.shapes.control)
            .background(if (selected) colors.surfaceRaised else colors.surface)
            .border(
                width = 1.dp,
                color = if (selected) colors.charge else colors.outline,
                shape = CellSenseTheme.shapes.control,
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = if (selected) CellSenseTheme.typography.labelStrong else CellSenseTheme.typography.label,
            color = if (selected) colors.onSurface else colors.onSurfaceMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun FooterModeCard(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = CellSenseTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CellSenseTheme.shapes.tile)
            .background(if (selected) colors.surfaceRaised else colors.surface)
            .border(
                width = 1.dp,
                color = if (selected) colors.charge else colors.outline,
                shape = CellSenseTheme.shapes.tile,
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = CellSenseTheme.typography.bodyStrong,
                color = colors.onSurface,
            )
            Text(
                text = description,
                style = CellSenseTheme.typography.label,
                color = colors.onSurfaceMuted,
            )
        }
        if (selected) {
            Icon(
                imageVector = CellSenseIcons.Filled.VerifiedUser,
                contentDescription = null,
                tint = colors.charge,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
