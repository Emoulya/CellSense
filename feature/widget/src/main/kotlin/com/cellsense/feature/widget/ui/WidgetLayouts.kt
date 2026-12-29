package com.cellsense.feature.widget.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.cellsense.core.common.navigation.WidgetDeepLinkTarget
import com.cellsense.core.designsystem.R as DesignR
import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.ui.R as UiR
import com.cellsense.core.ui.format.TelemetryFormatters
import com.cellsense.feature.widget.R as WidgetR
import com.cellsense.feature.widget.RefreshWidgetAction
import com.cellsense.feature.widget.model.WidgetDashboardFooterMode
import com.cellsense.feature.widget.model.WidgetTopAppItem
import com.cellsense.feature.widget.model.WidgetUiState
import com.cellsense.feature.widget.render.WidgetChartBitmapRenderer
import com.cellsense.feature.widget.theme.WidgetPalette
import com.cellsense.feature.widget.theme.WidgetThemeResolver
import com.cellsense.feature.widget.theme.WidgetTypography
import kotlin.math.abs
import kotlin.math.roundToInt

// Keep every Glance Row/Column safely below RemoteViews' hard 10-child template limit
// by using padding on child wrappers instead of Spacer nodes.

@Composable
internal fun WidgetLayout2x1(
    context: Context,
    state: WidgetUiState,
    palette: WidgetPalette,
) {
    val lCtx = WidgetThemeResolver.localizedContext(context, state.language)
    val accent = if (state.isCharging) palette.charge else palette.discharge
    val fillArgb = (if (state.isCharging) palette.base.chargeFill else palette.base.discharge).toArgb()
    val gauge = renderGauge(state, fillArgb, palette, segmentCount = 10, widthPx = 240, heightPx = 16)

    WidgetShell(
        palette = palette,
        paddingHorizontal = 10.dp,
        paddingVertical = 8.dp,
        onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.HOME),
    ) {
        Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    provider = ImageProvider(
                        if (state.isCharging) DesignR.drawable.ic_cs_filled_bolt
                        else DesignR.drawable.ic_cs_filled_battery5_bar,
                    ),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(accent),
                    modifier = GlanceModifier.size(16.dp),
                )
                Text(
                    text = "${state.levelPercent}%",
                    style = WidgetTypography.heroStrip(palette.onSurface),
                    maxLines = 1,
                    modifier = GlanceModifier.padding(start = 4.dp),
                )
                Spacer(GlanceModifier.defaultWeight())
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = TelemetryFormatters.formatPowerWatts(state.powerWatts),
                        style = WidgetTypography.metricValueCompact(accent),
                        maxLines = 1,
                    )
                    Text(
                        text = TelemetryFormatters.formatTemperature(state.temperatureCelsius, state.temperatureUnit),
                        style = WidgetTypography.label(palette.onSurfaceMuted),
                        maxLines = 1,
                    )
                }
            }
            Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp)) {
                Image(
                    provider = ImageProvider(gauge),
                    contentDescription = gaugeContentDescription(lCtx, state),
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxWidth().height(7.dp),
                )
            }
        }
    }
}

@Composable
internal fun WidgetLayout4x1(
    context: Context,
    state: WidgetUiState,
    palette: WidgetPalette,
) {
    val lCtx = WidgetThemeResolver.localizedContext(context, state.language)
    val accent = if (state.isCharging) palette.charge else palette.discharge
    val fillArgb = (if (state.isCharging) palette.base.chargeFill else palette.base.discharge).toArgb()
    val gauge = renderGauge(state, fillArgb, palette, segmentCount = 12, widthPx = 300, heightPx = 16)
    val statusText = statusLine(lCtx, state)
    val tempCompact = TelemetryFormatters.formatTemperatureCompact(state.temperatureCelsius, state.temperatureUnit)

    WidgetShell(
        palette = palette,
        paddingHorizontal = 12.dp,
        paddingVertical = 8.dp,
        onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.HOME),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = GlanceModifier.defaultWeight().padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        provider = ImageProvider(
                            if (state.isCharging) DesignR.drawable.ic_cs_filled_bolt
                            else DesignR.drawable.ic_cs_filled_battery5_bar,
                        ),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(accent),
                        modifier = GlanceModifier.size(16.dp),
                    )
                    Text(
                        text = "${state.levelPercent}%",
                        style = WidgetTypography.heroStrip(palette.onSurface),
                        maxLines = 1,
                        modifier = GlanceModifier.padding(start = 4.dp),
                    )
                    Text(
                        text = TelemetryFormatters.formatPowerWatts(state.powerWatts),
                        style = WidgetTypography.metricValueCompact(accent),
                        maxLines = 1,
                        modifier = GlanceModifier.padding(start = 8.dp),
                    )
                    Text(
                        text = "· ${TelemetryFormatters.formatCurrentMa(state.currentMa)} · $tempCompact",
                        style = WidgetTypography.metricValueCompact(palette.onSurface),
                        maxLines = 1,
                        modifier = GlanceModifier.padding(start = 6.dp),
                    )
                }
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(top = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        provider = ImageProvider(gauge),
                        contentDescription = gaugeContentDescription(lCtx, state),
                        contentScale = ContentScale.FillBounds,
                        modifier = GlanceModifier.width(96.dp).height(7.dp),
                    )
                    Text(
                        text = "$statusText · ${freshnessLabel(lCtx, state)}",
                        style = WidgetTypography.label(if (state.isStale) palette.charge else palette.onSurfaceMuted),
                        maxLines = 1,
                        modifier = GlanceModifier.padding(start = 8.dp),
                    )
                }
            }
            RefreshButton(lCtx = lCtx, palette = palette, size = 34.dp)
        }
    }
}

@Composable
internal fun WidgetLayout2x2(
    context: Context,
    state: WidgetUiState,
    palette: WidgetPalette,
) {
    val lCtx = WidgetThemeResolver.localizedContext(context, state.language)
    val accent = if (state.isCharging) palette.charge else palette.discharge
    val fillArgb = (if (state.isCharging) palette.base.chargeFill else palette.base.discharge).toArgb()
    val gauge = renderGauge(state, fillArgb, palette, segmentCount = 10, widthPx = 280, heightPx = 18)

    WidgetShell(
        palette = palette,
        paddingHorizontal = 10.dp,
        paddingVertical = 8.dp,
        onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.HOME),
    ) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            HeaderRow(lCtx = lCtx, state = state, palette = palette, showRefresh = true, compact = true)
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(top = 2.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = "${state.levelPercent}%",
                    style = TextStyle(
                        color = palette.onSurface,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = WidgetTypography.CondensedFamily,
                    ),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.defaultWeight())
                Text(
                    text = etaShort(lCtx, state),
                    style = TextStyle(
                        color = accent,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = WidgetTypography.BodyFamily,
                    ),
                    maxLines = 1,
                    modifier = GlanceModifier.padding(bottom = 3.dp),
                )
            }
            Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 3.dp)) {
                Image(
                    provider = ImageProvider(gauge),
                    contentDescription = gaugeContentDescription(lCtx, state),
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxWidth().height(7.dp),
                )
            }
            Spacer(GlanceModifier.defaultWeight())
            Column(modifier = GlanceModifier.fillMaxWidth().padding(top = 5.dp)) {
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    CompactGridTile(
                        label = lCtx.getString(UiR.string.widget_metric_watt_short),
                        value = TelemetryFormatters.formatPowerWatts(state.powerWatts),
                        valueColor = accent,
                        palette = palette,
                        modifier = GlanceModifier.defaultWeight().padding(end = 2.5.dp),
                        onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.WATTAGE),
                    )
                    CompactGridTile(
                        label = lCtx.getString(UiR.string.widget_metric_curr_short),
                        value = TelemetryFormatters.formatCurrentMa(state.currentMa, includeUnit = false),
                        valueColor = palette.onSurface,
                        palette = palette,
                        modifier = GlanceModifier.defaultWeight().padding(start = 2.5.dp),
                        onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, currentRoute(state)),
                    )
                }
                Row(modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp)) {
                    CompactGridTile(
                        label = lCtx.getString(UiR.string.widget_metric_temp_short),
                        value = TelemetryFormatters.formatTemperature(state.temperatureCelsius, state.temperatureUnit),
                        valueColor = tempColor(state, palette),
                        palette = palette,
                        modifier = GlanceModifier.defaultWeight().padding(end = 2.5.dp),
                        onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.TEMPERATURE),
                    )
                    CompactGridTile(
                        label = lCtx.getString(UiR.string.widget_metric_volt_short),
                        value = TelemetryFormatters.formatVoltageVWithUnit(state.voltageMv),
                        valueColor = palette.onSurface,
                        palette = palette,
                        modifier = GlanceModifier.defaultWeight().padding(start = 2.5.dp),
                        onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.VOLTAGE),
                    )
                }
            }
        }
    }
}

@Composable
internal fun WidgetLayout4x2(
    context: Context,
    state: WidgetUiState,
    palette: WidgetPalette,
) {
    val lCtx = WidgetThemeResolver.localizedContext(context, state.language)
    val accent = if (state.isCharging) palette.charge else palette.discharge
    val fillArgb = (if (state.isCharging) palette.base.chargeFill else palette.base.discharge).toArgb()
    val gauge = renderGauge(state, fillArgb, palette, segmentCount = 20, widthPx = 680, heightPx = 24)

    WidgetShell(
        palette = palette,
        paddingHorizontal = 12.dp,
        paddingVertical = 10.dp,
        onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.HOME),
    ) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            HeaderRow(lCtx = lCtx, state = state, palette = palette, showRefresh = true, compact = false)
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${state.levelPercent}%",
                    style = WidgetTypography.heroLarge(palette.onSurface),
                    maxLines = 1,
                )
                Column(modifier = GlanceModifier.defaultWeight().padding(start = 10.dp, end = 6.dp)) {
                    Text(
                        text = statusLine(lCtx, state),
                        style = WidgetTypography.caption(accent),
                        maxLines = 1,
                    )
                    Text(
                        text = rateLine(lCtx, state),
                        style = WidgetTypography.label(palette.onSurfaceMuted),
                        maxLines = 1,
                    )
                }
                HealthPill(
                    lCtx = lCtx,
                    state = state,
                    palette = palette,
                    onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.HEALTH),
                )
            }
            Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp)) {
                Image(
                    provider = ImageProvider(gauge),
                    contentDescription = gaugeContentDescription(lCtx, state),
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxWidth().height(11.dp),
                )
            }
            Spacer(GlanceModifier.defaultWeight())
            MetricsFourColumnRow(context = context, lCtx = lCtx, state = state, palette = palette)
        }
    }
}

@Composable
internal fun WidgetLayout2x3(
    context: Context,
    state: WidgetUiState,
    palette: WidgetPalette,
) {
    val lCtx = WidgetThemeResolver.localizedContext(context, state.language)
    val accent = if (state.isCharging) palette.charge else palette.discharge
    val accentArgb = (if (state.isCharging) palette.base.chargeFill else palette.base.discharge).toArgb()
    val gauge = renderGauge(state, accentArgb, palette, segmentCount = 10, widthPx = 280, heightPx = 18)
    val spark = WidgetChartBitmapRenderer.renderSparklineBitmap(
        points = state.trendPoints,
        primaryColorInt = accentArgb,
        tempColorInt = palette.base.charge.toArgb(),
        gridColorInt = palette.outlineColor.toArgb(),
        showTempOverlay = false,
        widthPx = 300,
        heightPx = 80,
    )

    WidgetShell(
        palette = palette,
        paddingHorizontal = 10.dp,
        paddingVertical = 6.dp,
        onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.HOME),
    ) {
        // 5 direct children max — safely under Glance's 10-child RemoteViews limit.
        Column(modifier = GlanceModifier.fillMaxSize()) {
            HeaderRow(lCtx = lCtx, state = state, palette = palette, showRefresh = true, compact = true)

            Column(modifier = GlanceModifier.fillMaxWidth().padding(top = 1.dp)) {
                Text(
                    text = "${state.levelPercent}%",
                    style = TextStyle(
                        color = palette.onSurface,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = WidgetTypography.CondensedFamily,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = statusLine(lCtx, state),
                    style = TextStyle(
                        color = accent,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = WidgetTypography.BodyFamily,
                    ),
                    maxLines = 1,
                )
                Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 3.dp)) {
                    Image(
                        provider = ImageProvider(gauge),
                        contentDescription = gaugeContentDescription(lCtx, state),
                        contentScale = ContentScale.FillBounds,
                        modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                    )
                }
            }

            Column(modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp)) {
                MetricListRow(
                    label = lCtx.getString(UiR.string.metric_voltage),
                    value = TelemetryFormatters.formatVoltageVWithUnit(state.voltageMv),
                    valueColor = palette.onSurface,
                    palette = palette,
                    topPadding = 0.dp,
                    onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.VOLTAGE),
                )
                MetricListRow(
                    label = lCtx.getString(UiR.string.metric_current),
                    value = TelemetryFormatters.formatCurrentMa(state.currentMa),
                    valueColor = palette.onSurface,
                    palette = palette,
                    topPadding = 2.dp,
                    onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, currentRoute(state)),
                )
                MetricListRow(
                    label = lCtx.getString(UiR.string.metric_power),
                    value = TelemetryFormatters.formatPowerWatts(state.powerWatts),
                    valueColor = accent,
                    palette = palette,
                    topPadding = 2.dp,
                    onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.WATTAGE),
                )
                MetricListRow(
                    label = lCtx.getString(UiR.string.widget_metric_temp_short),
                    value = TelemetryFormatters.formatTemperature(state.temperatureCelsius, state.temperatureUnit),
                    valueColor = tempColor(state, palette),
                    palette = palette,
                    topPadding = 2.dp,
                    onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.TEMPERATURE),
                )
            }

            Spacer(GlanceModifier.defaultWeight())

            Column(modifier = GlanceModifier.fillMaxWidth().padding(top = 3.dp)) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(palette.card)
                        .cornerRadius(8.dp)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                        .clickable(WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.HISTORY)),
                ) {
                    Column(modifier = GlanceModifier.fillMaxWidth()) {
                        Text(
                            text = lCtx.getString(UiR.string.widget_trend_6h),
                            style = TextStyle(
                                color = palette.onSurfaceMuted,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = WidgetTypography.BodyFamily,
                            ),
                            maxLines = 1,
                        )
                        Image(
                            provider = ImageProvider(spark),
                            contentDescription = lCtx.getString(UiR.string.widget_cd_sparkline),
                            contentScale = ContentScale.FillBounds,
                            modifier = GlanceModifier.fillMaxWidth().height(20.dp).padding(top = 1.dp),
                        )
                    }
                }
                Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 3.dp)) {
                    HealthPill(
                        lCtx = lCtx,
                        state = state,
                        palette = palette,
                        fullWidth = true,
                        compact = true,
                        onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.HEALTH),
                    )
                }
            }
        }
    }
}

@Composable
internal fun WidgetLayout4x4(
    context: Context,
    state: WidgetUiState,
    palette: WidgetPalette,
) {
    val lCtx = WidgetThemeResolver.localizedContext(context, state.language)
    val accent = if (state.isCharging) palette.charge else palette.discharge
    val accentArgb = (if (state.isCharging) palette.base.chargeFill else palette.base.discharge).toArgb()
    val gauge = renderGauge(state, accentArgb, palette, segmentCount = 20, widthPx = 680, heightPx = 24)
    val spark = WidgetChartBitmapRenderer.renderSparklineBitmap(
        points = state.trendPoints,
        primaryColorInt = accentArgb,
        tempColorInt = palette.base.charge.toArgb(),
        gridColorInt = palette.outlineColor.toArgb(),
        showTempOverlay = true,
        widthPx = 640,
        heightPx = 136,
    )

    WidgetShell(
        palette = palette,
        paddingHorizontal = 12.dp,
        paddingVertical = 10.dp,
        onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.HOME),
    ) {
        // 3 direct children — avoids Glance dropping the footer past child #10.
        Column(modifier = GlanceModifier.fillMaxSize()) {
            // 1. Header + Hero + Gauge + 4-tile Metrics
            Column(modifier = GlanceModifier.fillMaxWidth()) {
                HeaderRow(lCtx = lCtx, state = state, palette = palette, showRefresh = true, compact = false)
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${state.levelPercent}%",
                        style = WidgetTypography.heroLarge(palette.onSurface),
                        maxLines = 1,
                    )
                    Column(modifier = GlanceModifier.defaultWeight().padding(start = 10.dp, end = 6.dp)) {
                        Text(
                            text = statusLine(lCtx, state),
                            style = WidgetTypography.caption(accent),
                            maxLines = 1,
                        )
                        Text(
                            text = rateLine(lCtx, state),
                            style = WidgetTypography.label(palette.onSurfaceMuted),
                            maxLines = 1,
                        )
                    }
                    if (state.estimatedScreenOnLeftMs != null && !state.isCharging) {
                        Text(
                            text = lCtx.getString(
                                UiR.string.widget_screen_on_short,
                                TelemetryFormatters.formatDurationCompact(state.estimatedScreenOnLeftMs),
                            ),
                            style = WidgetTypography.labelStrong(palette.onSurface),
                            maxLines = 1,
                        )
                    } else {
                        HealthPill(
                            lCtx = lCtx,
                            state = state,
                            palette = palette,
                            onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.HEALTH),
                        )
                    }
                }
                Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 5.dp)) {
                    Image(
                        provider = ImageProvider(gauge),
                        contentDescription = gaugeContentDescription(lCtx, state),
                        contentScale = ContentScale.FillBounds,
                        modifier = GlanceModifier.fillMaxWidth().height(10.dp),
                    )
                }
                Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 8.dp)) {
                    MetricsFourColumnRow(context = context, lCtx = lCtx, state = state, palette = palette)
                }
            }

            // 2. 6h Trend panel
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clickable(WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.HISTORY)),
            ) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(palette.card)
                        .cornerRadius(12.dp)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Column(modifier = GlanceModifier.fillMaxWidth()) {
                        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = lCtx.getString(UiR.string.widget_trend_6h),
                                style = WidgetTypography.labelStrong(palette.onSurface),
                                maxLines = 1,
                            )
                            Spacer(GlanceModifier.defaultWeight())
                            Text(
                                text = lCtx.getString(
                                    UiR.string.widget_avg_peak_footer,
                                    TelemetryFormatters.formatPowerWatts(state.trendAvgWatts),
                                    TelemetryFormatters.formatTemperature(state.trendPeakTempC, state.temperatureUnit),
                                ),
                                style = WidgetTypography.label(palette.onSurfaceMuted),
                                maxLines = 1,
                            )
                        }
                        if (state.trendPoints.size >= 2) {
                            Image(
                                provider = ImageProvider(spark),
                                contentDescription = lCtx.getString(UiR.string.widget_cd_sparkline),
                                contentScale = ContentScale.FillBounds,
                                modifier = GlanceModifier.fillMaxWidth().height(52.dp).padding(top = 4.dp),
                            )
                        } else {
                            Box(
                                modifier = GlanceModifier.fillMaxWidth().height(52.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = lCtx.getString(UiR.string.widget_collecting_trend),
                                    style = WidgetTypography.label(palette.onSurfaceMuted),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // 3. Dedicated Footer (Sessions & Health vs Top 3 App Drain Today)
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
                    .padding(top = 8.dp),
            ) {
                when (state.footerMode) {
                    WidgetDashboardFooterMode.SESSIONS_AND_HEALTH -> SessionsAndHealthFooter(
                        context = context,
                        lCtx = lCtx,
                        state = state,
                        palette = palette,
                    )
                    WidgetDashboardFooterMode.APP_DRAIN -> TopAppDrainFooter(
                        context = context,
                        lCtx = lCtx,
                        state = state,
                        palette = palette,
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionsAndHealthFooter(
    context: Context,
    lCtx: Context,
    state: WidgetUiState,
    palette: WidgetPalette,
) {
    val activeCharge = state.latestChargingSession
    val activeDischarge = state.latestDischargeSession
    val showCharge = state.isCharging && activeCharge != null
    val sessionRoute = if (showCharge) WidgetDeepLinkTarget.HISTORY else WidgetDeepLinkTarget.DISCHARGE

    Row(modifier = GlanceModifier.fillMaxSize()) {
        // Left: Charging or Discharge session card
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxHeight()
                .padding(end = 4.dp)
                .clickable(WidgetDeepLinkIntentFactory.openRouteAction(context, sessionRoute)),
        ) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(palette.card)
                    .cornerRadius(12.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            provider = ImageProvider(DesignR.drawable.ic_cs_outlined_schedule),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(if (showCharge) palette.charge else palette.discharge),
                            modifier = GlanceModifier.size(13.dp),
                        )
                        Text(
                            text = lCtx.getString(
                                if (showCharge) UiR.string.widget_charging_session
                                else UiR.string.widget_discharge_session,
                            ),
                            style = WidgetTypography.labelStrong(palette.onSurface),
                            maxLines = 1,
                            modifier = GlanceModifier.padding(start = 4.dp),
                        )
                    }
                    when {
                        showCharge -> {
                            Text(
                                text = "${activeCharge.startLevelPct}% → ${activeCharge.endLevelPct}%",
                                style = WidgetTypography.metricValue(palette.charge),
                                maxLines = 1,
                                modifier = GlanceModifier.padding(top = 3.dp),
                            )
                            Text(
                                text = "${TelemetryFormatters.formatDurationCompact(activeCharge.durationMs)} · avg ${TelemetryFormatters.formatPowerWatts(activeCharge.avgPowerWatts.toFloat())}",
                                style = WidgetTypography.label(palette.onSurfaceMuted),
                                maxLines = 1,
                            )
                            Text(
                                text = "Peak ${TelemetryFormatters.formatPowerWatts(activeCharge.peakPowerWatts.toFloat())} · ${TelemetryFormatters.formatTemperatureCompact(activeCharge.maxTempC.toFloat(), state.temperatureUnit)}",
                                style = WidgetTypography.label(palette.onSurfaceMuted),
                                maxLines = 1,
                            )
                        }
                        activeDischarge != null -> {
                            Text(
                                text = "−${activeDischarge.droppedPct}% · ${TelemetryFormatters.formatCapacityMah(activeDischarge.usedMah.toInt())}",
                                style = WidgetTypography.metricValue(palette.discharge),
                                maxLines = 1,
                                modifier = GlanceModifier.padding(top = 3.dp),
                            )
                            Text(
                                text = TelemetryFormatters.formatDurationCompact(activeDischarge.durationMs),
                                style = WidgetTypography.label(palette.onSurfaceMuted),
                                maxLines = 1,
                            )
                            Text(
                                text = "${lCtx.getString(UiR.string.widget_screen_on_short, TelemetryFormatters.formatDurationCompact(activeDischarge.screenOnDurationMs))} · ${lCtx.getString(UiR.string.widget_screen_off_short, TelemetryFormatters.formatDurationCompact(activeDischarge.screenOffDurationMs))}",
                                style = WidgetTypography.label(palette.onSurfaceMuted),
                                maxLines = 1,
                            )
                        }
                        else -> {
                            Text(
                                text = lCtx.getString(UiR.string.widget_no_session),
                                style = WidgetTypography.label(palette.onSurfaceMuted),
                                maxLines = 1,
                                modifier = GlanceModifier.padding(top = 3.dp),
                            )
                        }
                    }
                }
            }
        }

        // Right: Battery Health & Cycles card
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxHeight()
                .padding(start = 4.dp)
                .clickable(WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.HEALTH)),
        ) {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(palette.card)
                    .cornerRadius(12.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            provider = ImageProvider(DesignR.drawable.ic_cs_outlined_monitor_heart),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(healthColor(state.healthTier, palette)),
                            modifier = GlanceModifier.size(13.dp),
                        )
                        Text(
                            text = lCtx.getString(UiR.string.widget_health_title),
                            style = WidgetTypography.labelStrong(palette.onSurface),
                            maxLines = 1,
                            modifier = GlanceModifier.padding(start = 4.dp),
                        )
                    }
                    val healthPct = state.healthPercent
                    Text(
                        text = if (healthPct != null && state.healthTier != BatteryHealthTier.CALIBRATING) {
                            "$healthPct%"
                        } else {
                            lCtx.getString(UiR.string.widget_health_calibrating)
                        },
                        style = WidgetTypography.metricValue(healthColor(state.healthTier, palette)),
                        maxLines = 1,
                        modifier = GlanceModifier.padding(top = 3.dp),
                    )
                    val capText = if (state.estimatedCapMah != null && state.designCapMah != null) {
                        "${TelemetryFormatters.formatCapacityMah(state.estimatedCapMah, includeUnit = false)} / ${TelemetryFormatters.formatCapacityMah(state.designCapMah)}"
                    } else if (state.designCapMah != null) {
                        TelemetryFormatters.formatCapacityMah(state.designCapMah)
                    } else {
                        lCtx.getString(UiR.string.widget_health_sessions, state.validSessionCount)
                    }
                    Text(
                        text = capText,
                        style = WidgetTypography.label(palette.onSurfaceMuted),
                        maxLines = 1,
                    )
                    Text(
                        text = "${lCtx.getString(UiR.string.widget_health_cycles, state.chargeCycles)} · ${lCtx.getString(UiR.string.widget_health_sessions, state.validSessionCount)}",
                        style = WidgetTypography.label(palette.onSurfaceMuted),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopAppDrainFooter(
    context: Context,
    lCtx: Context,
    state: WidgetUiState,
    palette: WidgetPalette,
) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(palette.card)
            .cornerRadius(12.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .clickable(WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.USAGE)),
    ) {
        Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    provider = ImageProvider(DesignR.drawable.ic_cs_outlined_apps),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(palette.discharge),
                    modifier = GlanceModifier.size(13.dp),
                )
                Text(
                    text = lCtx.getString(UiR.string.widget_top_drain_today),
                    style = WidgetTypography.labelStrong(palette.onSurface),
                    maxLines = 1,
                    modifier = GlanceModifier.padding(start = 4.dp),
                )
                Spacer(GlanceModifier.defaultWeight())
                Text(
                    text = lCtx.getString(UiR.string.widget_health_cycles, state.chargeCycles),
                    style = WidgetTypography.label(palette.onSurfaceMuted),
                    maxLines = 1,
                )
            }
            Column(modifier = GlanceModifier.fillMaxWidth().padding(top = 5.dp)) {
                when {
                    !state.hasUsagePermission -> {
                        Text(
                            text = lCtx.getString(UiR.string.widget_grant_usage_access),
                            style = WidgetTypography.caption(palette.charge),
                            maxLines = 1,
                        )
                    }
                    state.topDrainApps.isEmpty() -> {
                        Text(
                            text = lCtx.getString(UiR.string.widget_no_app_drain),
                            style = WidgetTypography.label(palette.onSurfaceMuted),
                            maxLines = 1,
                        )
                    }
                    else -> {
                        state.topDrainApps.forEachIndexed { idx, app ->
                            TopDrainRow(
                                item = app,
                                palette = palette,
                                topPadding = if (idx == 0) 0.dp else 4.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopDrainRow(
    item: WidgetTopAppItem,
    palette: WidgetPalette,
    topPadding: Dp,
) {
    val barBitmap = WidgetChartBitmapRenderer.renderDrainBarBitmap(
        shareFraction = item.shareFraction,
        fillColorInt = palette.base.discharge.toArgb(),
        trackColorInt = palette.outlineColor.toArgb(),
        widthPx = 160,
        heightPx = 10,
    )
    val drainText = if (item.drainMah >= 1.0) {
        TelemetryFormatters.formatCapacityMah(item.drainMah.roundToInt())
    } else {
        TelemetryFormatters.formatUsageDurationMillis(item.foregroundMs)
    }

    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(top = topPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = item.appLabel,
            style = WidgetTypography.labelStrong(palette.onSurface),
            maxLines = 1,
            modifier = GlanceModifier.width(88.dp),
        )
        Box(modifier = GlanceModifier.defaultWeight().padding(horizontal = 6.dp)) {
            Image(
                provider = ImageProvider(barBitmap),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier.fillMaxWidth().height(5.dp),
            )
        }
        Text(
            text = "$drainText · ${TelemetryFormatters.formatDurationCompact(item.foregroundMs)}",
            style = WidgetTypography.label(palette.onSurfaceMuted),
            maxLines = 1,
        )
    }
}

@Composable
private fun WidgetShell(
    palette: WidgetPalette,
    paddingHorizontal: Dp,
    paddingVertical: Dp,
    onClick: Action,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(WidgetR.dimen.widget_corner_radius)
            .background(palette.background)
            .padding(horizontal = paddingHorizontal, vertical = paddingVertical)
            .clickable(onClick),
    ) {
        content()
    }
}

@Composable
private fun HeaderRow(
    lCtx: Context,
    state: WidgetUiState,
    palette: WidgetPalette,
    showRefresh: Boolean,
    compact: Boolean,
) {
    val accent = if (state.isCharging) palette.charge else palette.discharge
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Image(
            provider = ImageProvider(
                if (state.isCharging) DesignR.drawable.ic_cs_filled_bolt
                else DesignR.drawable.ic_cs_filled_battery5_bar,
            ),
            contentDescription = null,
            colorFilter = ColorFilter.tint(accent),
            modifier = GlanceModifier.size(if (compact) 11.dp else 13.dp),
        )
        Text(
            text = lCtx.getString(UiR.string.app_title),
            style = WidgetTypography.labelStrong(palette.onSurface),
            maxLines = 1,
            modifier = GlanceModifier.padding(start = 4.dp),
        )
        Spacer(GlanceModifier.defaultWeight())
        Text(
            text = freshnessLabel(lCtx, state),
            style = WidgetTypography.label(if (state.isStale) palette.charge else palette.onSurfaceMuted),
            maxLines = 1,
        )
        if (showRefresh) {
            Box(modifier = GlanceModifier.padding(start = if (compact) 2.dp else 4.dp)) {
                RefreshButton(lCtx = lCtx, palette = palette, size = if (compact) 20.dp else 26.dp)
            }
        }
    }
}

@Composable
private fun RefreshButton(
    lCtx: Context,
    palette: WidgetPalette,
    size: Dp,
) {
    Box(
        modifier = GlanceModifier
            .size(size)
            .cornerRadius(size / 2)
            .clickable(actionRunCallback<RefreshWidgetAction>()),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(WidgetR.drawable.ic_cs_outlined_refresh),
            contentDescription = lCtx.getString(UiR.string.widget_cd_refresh),
            colorFilter = ColorFilter.tint(palette.onSurfaceMuted),
            modifier = GlanceModifier.size(if (size <= 22.dp) 13.dp else 15.dp),
        )
    }
}

@Composable
private fun MetricsFourColumnRow(
    context: Context,
    lCtx: Context,
    state: WidgetUiState,
    palette: WidgetPalette,
) {
    val accent = if (state.isCharging) palette.charge else palette.discharge
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        MetricTile(
            label = lCtx.getString(UiR.string.metric_voltage),
            value = TelemetryFormatters.formatVoltageVWithUnit(state.voltageMv),
            valueColor = palette.onSurface,
            palette = palette,
            modifier = GlanceModifier.defaultWeight().padding(end = 3.dp),
            onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.VOLTAGE),
        )
        MetricTile(
            label = "${lCtx.getString(UiR.string.metric_current)} mA",
            value = TelemetryFormatters.formatCurrentMa(state.currentMa, includeUnit = false),
            valueColor = palette.onSurface,
            palette = palette,
            modifier = GlanceModifier.defaultWeight().padding(horizontal = 3.dp),
            onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, currentRoute(state)),
        )
        MetricTile(
            label = lCtx.getString(UiR.string.metric_power),
            value = TelemetryFormatters.formatPowerWatts(state.powerWatts),
            valueColor = accent,
            palette = palette,
            modifier = GlanceModifier.defaultWeight().padding(horizontal = 3.dp),
            onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.WATTAGE),
        )
        MetricTile(
            label = lCtx.getString(UiR.string.widget_metric_temp_short),
            value = TelemetryFormatters.formatTemperature(state.temperatureCelsius, state.temperatureUnit),
            valueColor = tempColor(state, palette),
            palette = palette,
            modifier = GlanceModifier.defaultWeight().padding(start = 3.dp),
            onClick = WidgetDeepLinkIntentFactory.openRouteAction(context, WidgetDeepLinkTarget.TEMPERATURE),
        )
    }
}

@Composable
private fun CompactGridTile(
    label: String,
    value: String,
    valueColor: ColorProvider,
    palette: WidgetPalette,
    modifier: GlanceModifier,
    onClick: Action,
) {
    Box(modifier = modifier.clickable(onClick)) {
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(palette.card)
                .cornerRadius(8.dp)
                .padding(horizontal = 6.dp, vertical = 3.5.dp),
        ) {
            Column {
                Text(
                    text = label,
                    style = TextStyle(
                        color = palette.onSurfaceMuted,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Normal,
                        fontFamily = WidgetTypography.BodyFamily,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = value,
                    style = TextStyle(
                        color = valueColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = WidgetTypography.CondensedFamily,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    valueColor: ColorProvider,
    palette: WidgetPalette,
    modifier: GlanceModifier = GlanceModifier,
    onClick: Action,
) {
    Box(modifier = modifier.clickable(onClick)) {
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(palette.card)
                .cornerRadius(9.dp)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Column {
                Text(
                    text = label,
                    style = WidgetTypography.label(palette.onSurfaceMuted),
                    maxLines = 1,
                )
                Text(
                    text = value,
                    style = WidgetTypography.metricValue(valueColor),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun MetricListRow(
    label: String,
    value: String,
    valueColor: ColorProvider,
    palette: WidgetPalette,
    topPadding: Dp,
    onClick: Action,
) {
    Box(modifier = GlanceModifier.fillMaxWidth().padding(top = topPadding).clickable(onClick)) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(palette.card)
                .cornerRadius(7.dp)
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = TextStyle(
                    color = palette.onSurfaceMuted,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Normal,
                    fontFamily = WidgetTypography.BodyFamily,
                ),
                maxLines = 1,
            )
            Spacer(GlanceModifier.defaultWeight())
            Text(
                text = value,
                style = TextStyle(
                    color = valueColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = WidgetTypography.CondensedFamily,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun HealthPill(
    lCtx: Context,
    state: WidgetUiState,
    palette: WidgetPalette,
    fullWidth: Boolean = false,
    compact: Boolean = false,
    onClick: Action,
) {
    val pillColor = healthColor(state.healthTier, palette)
    val label = if (state.healthPercent != null && state.healthTier != BatteryHealthTier.CALIBRATING) {
        "${state.healthPercent}% · ${state.chargeCycles}c"
    } else {
        lCtx.getString(UiR.string.widget_health_calibrating)
    }
    Box(
        modifier = (if (fullWidth) GlanceModifier.fillMaxWidth() else GlanceModifier)
            .background(palette.card)
            .cornerRadius(if (compact) 7.dp else 8.dp)
            .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 3.dp else 4.5.dp)
            .clickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                provider = ImageProvider(DesignR.drawable.ic_cs_outlined_monitor_heart),
                contentDescription = null,
                colorFilter = ColorFilter.tint(pillColor),
                modifier = GlanceModifier.size(if (compact) 11.dp else 12.dp),
            )
            Text(
                text = label,
                style = if (compact) {
                    TextStyle(
                        color = palette.onSurface,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = WidgetTypography.BodyFamily,
                    )
                } else {
                    WidgetTypography.labelStrong(palette.onSurface)
                },
                maxLines = 1,
                modifier = GlanceModifier.padding(start = 4.dp),
            )
        }
    }
}

private fun renderGauge(
    state: WidgetUiState,
    fillArgb: Int,
    palette: WidgetPalette,
    segmentCount: Int,
    widthPx: Int,
    heightPx: Int,
): Bitmap = WidgetChartBitmapRenderer.renderSegmentedGaugeBitmap(
    levelPercent = state.levelPercent,
    fillColorInt = fillArgb,
    trackColorInt = palette.outlineColor.toArgb(),
    segmentCount = segmentCount,
    isCharging = state.isCharging,
    widthPx = widthPx,
    heightPx = heightPx,
)

private fun currentRoute(state: WidgetUiState): WidgetDeepLinkTarget =
    if (state.isCharging) WidgetDeepLinkTarget.CURRENT_CHARGING
    else WidgetDeepLinkTarget.CURRENT_DISCHARGING

private fun tempColor(state: WidgetUiState, palette: WidgetPalette) = when {
    state.temperatureCelsius >= 42f -> palette.negative
    state.temperatureCelsius >= 35f -> palette.charge
    else -> palette.onSurface
}

private fun healthColor(tier: BatteryHealthTier, palette: WidgetPalette) = when (tier) {
    BatteryHealthTier.GOOD -> palette.positive
    BatteryHealthTier.FAIR -> palette.charge
    BatteryHealthTier.POOR -> palette.negative
    BatteryHealthTier.CALIBRATING -> palette.onSurfaceMuted
}

private fun statusLine(lCtx: Context, state: WidgetUiState): String = when {
    state.isFull -> lCtx.getString(UiR.string.widget_status_full)
    state.isCharging && state.timeToFullMs != null ->
        "${lCtx.getString(UiR.string.widget_status_charging)} · ${lCtx.getString(UiR.string.widget_full_in_short, TelemetryFormatters.formatDurationCompact(state.timeToFullMs))}"
    state.isCharging -> lCtx.getString(UiR.string.widget_status_charging)
    state.status == ChargeStatus.NOT_CHARGING -> lCtx.getString(UiR.string.widget_status_plugged)
    state.estimatedTotalLifeMs != null ->
        "${lCtx.getString(UiR.string.widget_status_discharging)} · ${lCtx.getString(UiR.string.widget_left_short, TelemetryFormatters.formatDurationCompact(state.estimatedTotalLifeMs))}"
    else -> lCtx.getString(UiR.string.widget_status_discharging)
}

private fun etaShort(lCtx: Context, state: WidgetUiState): String = when {
    state.isFull -> lCtx.getString(UiR.string.widget_status_full)
    state.isCharging && state.timeToFullMs != null ->
        lCtx.getString(UiR.string.widget_full_in_short, TelemetryFormatters.formatDurationCompact(state.timeToFullMs))
    state.estimatedTotalLifeMs != null ->
        lCtx.getString(UiR.string.widget_left_short, TelemetryFormatters.formatDurationCompact(state.estimatedTotalLifeMs))
    else -> statusWord(lCtx, state)
}

private fun statusWord(lCtx: Context, state: WidgetUiState): String = when {
    state.isFull -> lCtx.getString(UiR.string.widget_status_full)
    state.isCharging -> lCtx.getString(UiR.string.widget_status_charging)
    state.status == ChargeStatus.NOT_CHARGING -> lCtx.getString(UiR.string.widget_status_plugged)
    else -> lCtx.getString(UiR.string.widget_status_discharging)
}

private fun rateLine(lCtx: Context, state: WidgetUiState): String = if (state.isCharging) {
    "${TelemetryFormatters.formatSignedRate(abs(state.chargeRatePctPerMin), decimals = 1)} ${lCtx.getString(UiR.string.rate_per_min)}"
} else {
    "${TelemetryFormatters.formatSignedRate(-abs(state.drainRatePctPerHour), decimals = 1)} ${lCtx.getString(UiR.string.rate_per_hr)}"
}

private fun freshnessLabel(lCtx: Context, state: WidgetUiState): String = when {
    !state.isMonitorEnabled -> lCtx.getString(UiR.string.widget_status_monitor_off)
    state.isStale && state.ageMinutes >= 60L -> lCtx.getString(UiR.string.widget_status_age_hr, state.ageMinutes / 60L)
    state.isStale -> lCtx.getString(UiR.string.widget_status_age_min, state.ageMinutes.coerceAtLeast(1L))
    else -> lCtx.getString(UiR.string.widget_status_live)
}

private fun gaugeContentDescription(lCtx: Context, state: WidgetUiState): String =
    lCtx.getString(UiR.string.widget_cd_gauge, state.levelPercent, statusWord(lCtx, state))
