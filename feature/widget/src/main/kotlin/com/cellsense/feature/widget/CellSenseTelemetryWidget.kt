package com.cellsense.feature.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.provideContent
import com.cellsense.core.domain.repository.WidgetRefreshReason
import com.cellsense.core.model.AppLanguage
import com.cellsense.feature.widget.data.CellSenseWidgetEntryPoint
import com.cellsense.feature.widget.data.WidgetStateBuilder
import com.cellsense.feature.widget.model.WidgetDashboardFooterMode
import com.cellsense.feature.widget.model.WidgetSizeVariant
import com.cellsense.feature.widget.theme.WidgetThemeResolver
import com.cellsense.feature.widget.ui.WidgetLayout2x1
import com.cellsense.feature.widget.ui.WidgetLayout2x2
import com.cellsense.feature.widget.ui.WidgetLayout2x3
import com.cellsense.feature.widget.ui.WidgetLayout4x1
import com.cellsense.feature.widget.ui.WidgetLayout4x2
import com.cellsense.feature.widget.ui.WidgetLayout4x4
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.withContext
import java.util.Locale

abstract class BaseCellSenseTelemetryWidget(
    val variant: WidgetSizeVariant,
) : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(RESPONSIVE_SIZES)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appContext = context.applicationContext
        val entryPoint = EntryPointAccessors.fromApplication(
            appContext,
            CellSenseWidgetEntryPoint::class.java,
        )
        val appWidgetId = runCatching {
            GlanceAppWidgetManager(appContext).getAppWidgetId(id)
        }.getOrDefault(AppWidgetManager.INVALID_APPWIDGET_ID)

        val state = withContext(entryPoint.ioDispatcher()) {
            val config = entryPoint.widgetPreferencesStore().getConfig(appWidgetId)
            WidgetStateBuilder.loadState(
                telemetryRepository = entryPoint.telemetryRepository(),
                hardwareSource = entryPoint.hardwareSource(),
                sessionRepository = entryPoint.sessionRepository(),
                usageRepository = entryPoint.usageRepository(),
                settingsRepository = entryPoint.settingsRepository(),
                config = config,
                defaultFooterMode = variant.defaultFooterMode,
                isSystemDark = WidgetThemeResolver.isDarkSystem(appContext),
            )
        }
        val palette = WidgetThemeResolver.palette(
            isDark = state.isDarkTheme,
            backgroundStyle = state.backgroundStyle,
        )

        provideContent {
            val size = LocalSize.current
            when {
                size.height < 110.dp && size.width >= 230.dp ->
                    WidgetLayout4x1(context = appContext, state = state, palette = palette)
                size.height < 110.dp ->
                    WidgetLayout2x1(context = appContext, state = state, palette = palette)
                size.width >= 230.dp && size.height >= 250.dp ->
                    WidgetLayout4x4(context = appContext, state = state, palette = palette)
                size.width >= 230.dp ->
                    WidgetLayout4x2(context = appContext, state = state, palette = palette)
                size.height >= 200.dp ->
                    WidgetLayout2x3(context = appContext, state = state, palette = palette)
                else ->
                    WidgetLayout2x2(context = appContext, state = state, palette = palette)
            }
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val isDark = WidgetThemeResolver.isDarkSystem(context)
        val isIndonesian = Locale.getDefault().language.let { it == "id" || it == "in" }
        val state = WidgetStateBuilder.samplePreviewState(
            footerMode = variant.defaultFooterMode,
            isDark = isDark,
            language = if (isIndonesian) AppLanguage.INDONESIAN else AppLanguage.ENGLISH,
        )
        val palette = WidgetThemeResolver.palette(isDark = isDark, backgroundStyle = state.backgroundStyle)

        provideContent {
            when (variant) {
                WidgetSizeVariant.STRIP_4X1 -> WidgetLayout4x1(context, state, palette)
                WidgetSizeVariant.COMPACT_2X2 -> WidgetLayout2x2(context, state, palette)
                WidgetSizeVariant.WIDE_4X2 -> WidgetLayout4x2(context, state, palette)
                WidgetSizeVariant.TALL_2X3 -> WidgetLayout2x3(context, state, palette)
                WidgetSizeVariant.DASHBOARD_4X4_HEALTH,
                WidgetSizeVariant.DASHBOARD_4X4_USAGE,
                -> WidgetLayout4x4(context, state, palette)
            }
        }
    }

    companion object {
        val SIZE_2X1 = DpSize(110.dp, 56.dp)
        val SIZE_4X1 = DpSize(240.dp, 56.dp)
        val SIZE_2X2 = DpSize(110.dp, 118.dp)
        val SIZE_4X2 = DpSize(240.dp, 118.dp)
        val SIZE_2X3 = DpSize(110.dp, 210.dp)
        val SIZE_4X4 = DpSize(240.dp, 260.dp)

        val RESPONSIVE_SIZES: Set<DpSize> = setOf(
            SIZE_2X1,
            SIZE_4X1,
            SIZE_2X2,
            SIZE_4X2,
            SIZE_2X3,
            SIZE_4X4,
        )
    }
}

// Distinct subclasses are required because GlanceAppWidget.updateAll() matches sessions by javaClass.
class CellSenseWidget4x1 : BaseCellSenseTelemetryWidget(WidgetSizeVariant.STRIP_4X1)
class CellSenseWidget2x2 : BaseCellSenseTelemetryWidget(WidgetSizeVariant.COMPACT_2X2)
class CellSenseWidget4x2 : BaseCellSenseTelemetryWidget(WidgetSizeVariant.WIDE_4X2)
class CellSenseWidget2x3 : BaseCellSenseTelemetryWidget(WidgetSizeVariant.TALL_2X3)
class CellSenseWidget4x4Health : BaseCellSenseTelemetryWidget(WidgetSizeVariant.DASHBOARD_4X4_HEALTH)
class CellSenseWidget4x4Usage : BaseCellSenseTelemetryWidget(WidgetSizeVariant.DASHBOARD_4X4_USAGE)

class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            CellSenseWidgetEntryPoint::class.java,
        )
        withContext(entryPoint.ioDispatcher()) {
            runCatching { entryPoint.hardwareSource().readCurrentSnapshot() }
            entryPoint.widgetUpdateCoordinator().refreshAll(WidgetRefreshReason.MANUAL_ACTION)
        }
    }
}

abstract class BaseCellSenseWidgetReceiver(
    override val glanceAppWidget: GlanceAppWidget,
) : GlanceAppWidgetReceiver() {

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            CellSenseWidgetEntryPoint::class.java,
        )
        entryPoint.widgetUpdateCoordinator().onWidgetsDeleted(appWidgetIds)
    }
}

class CellSenseWidget4x1Receiver : BaseCellSenseWidgetReceiver(CellSenseWidget4x1())
class CellSenseWidget2x2Receiver : BaseCellSenseWidgetReceiver(CellSenseWidget2x2())
class CellSenseWidget4x2Receiver : BaseCellSenseWidgetReceiver(CellSenseWidget4x2())
class CellSenseWidget2x3Receiver : BaseCellSenseWidgetReceiver(CellSenseWidget2x3())
class CellSenseWidget4x4HealthReceiver : BaseCellSenseWidgetReceiver(CellSenseWidget4x4Health())
class CellSenseWidget4x4UsageReceiver : BaseCellSenseWidgetReceiver(CellSenseWidget4x4Usage())

internal fun receiverDefaultFooterMode(providerClassName: String?): WidgetDashboardFooterMode =
    if (providerClassName == CellSenseWidget4x4UsageReceiver::class.java.name) {
        WidgetDashboardFooterMode.APP_DRAIN
    } else {
        WidgetDashboardFooterMode.SESSIONS_AND_HEALTH
    }
