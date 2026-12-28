package com.cellsense.feature.widget.coordinator

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import com.cellsense.core.common.di.ApplicationScope
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.domain.repository.WidgetRefreshReason
import com.cellsense.core.domain.repository.WidgetRefresher
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.feature.widget.CellSenseWidget2x2
import com.cellsense.feature.widget.CellSenseWidget2x2Receiver
import com.cellsense.feature.widget.CellSenseWidget2x3
import com.cellsense.feature.widget.CellSenseWidget2x3Receiver
import com.cellsense.feature.widget.CellSenseWidget4x1
import com.cellsense.feature.widget.CellSenseWidget4x1Receiver
import com.cellsense.feature.widget.CellSenseWidget4x2
import com.cellsense.feature.widget.CellSenseWidget4x2Receiver
import com.cellsense.feature.widget.CellSenseWidget4x4Health
import com.cellsense.feature.widget.CellSenseWidget4x4HealthReceiver
import com.cellsense.feature.widget.CellSenseWidget4x4Usage
import com.cellsense.feature.widget.CellSenseWidget4x4UsageReceiver
import com.cellsense.feature.widget.data.WidgetPreferencesStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WidgetUpdateCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesStore: WidgetPreferencesStore,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope private val applicationScope: CoroutineScope,
) : WidgetRefresher {

    private val updateMutex = Mutex()

    @Volatile
    private var lastPushMs: Long = 0L

    @Volatile
    private var lastLevelPct: Int = -1

    @Volatile
    private var lastStatus: ChargeStatus? = null

    @Volatile
    private var lastScreenOn: Boolean? = null

    override suspend fun refreshAll(reason: WidgetRefreshReason) {
        withContext(ioDispatcher) {
            if (!hasAnyActiveWidget()) return@withContext
            updateMutex.withLock {
                updateAllVariants()
                lastPushMs = System.currentTimeMillis()
            }
        }
    }

    override suspend fun onTelemetrySnapshot(
        snapshot: BatterySnapshot,
        force: Boolean,
    ) {
        withContext(ioDispatcher) {
            if (!hasAnyActiveWidget()) return@withContext
            val decision = shouldPushUpdate(
                snapshot = snapshot,
                force = force,
                lastPushMs = lastPushMs,
                lastLevelPct = lastLevelPct,
                lastStatus = lastStatus,
                lastScreenOn = lastScreenOn,
            )
            lastLevelPct = snapshot.levelPercent
            lastStatus = snapshot.status
            lastScreenOn = snapshot.isScreenOn
            if (!decision) return@withContext

            updateMutex.withLock {
                updateAllVariants()
                lastPushMs = snapshot.timestampMs
            }
        }
    }

    suspend fun refreshSingleWidget(appWidgetId: Int) {
        withContext(ioDispatcher) {
            runCatching {
                val manager = GlanceAppWidgetManager(context)
                val glanceId = manager.getGlanceIdBy(appWidgetId)
                val info = AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)
                val entry = entryForProvider(info?.provider?.className)
                entry.widgetFactory().update(context, glanceId)
            }.onFailure {
                Log.w(TAG, "Single widget refresh failed for id=$appWidgetId", it)
            }
        }
    }

    fun onWidgetsDeleted(appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        applicationScope.launch(ioDispatcher) {
            appWidgetIds.forEach { id ->
                preferencesStore.deleteConfig(id)
            }
        }
    }

    suspend fun publishGeneratedPreviewsIfDue(force: Boolean = false) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        withContext(ioDispatcher) {
            val now = System.currentTimeMillis()
            val lastPublish = preferencesStore.getLastPreviewPublishMs()
            if (!force && (now - lastPublish) < PREVIEW_PUBLISH_INTERVAL_MS) return@withContext

            val glanceManager = GlanceAppWidgetManager(context)
            var publishedAny = false

            WIDGET_ENTRIES.forEach { entry ->
                runCatching {
                    glanceManager.setWidgetPreviews(receiver = entry.receiverClass.kotlin)
                    publishedAny = true
                }.onFailure {
                    Log.w(TAG, "setWidgetPreviews failed for ${entry.receiverClass.simpleName}", it)
                }
            }
            if (publishedAny) {
                preferencesStore.setLastPreviewPublishMs(now)
            }
        }
    }

    private fun hasAnyActiveWidget(): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return WIDGET_ENTRIES.any { entry ->
            manager.getAppWidgetIds(ComponentName(context, entry.receiverClass)).isNotEmpty()
        }
    }

    private suspend fun updateAllVariants() {
        val manager = AppWidgetManager.getInstance(context)
        WIDGET_ENTRIES.forEach { entry ->
            val hasInstance = manager
                .getAppWidgetIds(ComponentName(context, entry.receiverClass))
                .isNotEmpty()
            if (hasInstance) {
                runCatching {
                    entry.widgetFactory().updateAll(context)
                }.onFailure {
                    Log.w(TAG, "updateAll failed for ${entry.receiverClass.simpleName}", it)
                }
            }
        }
    }

    private fun entryForProvider(className: String?): WidgetRegistryEntry =
        WIDGET_ENTRIES.firstOrNull { it.receiverClass.name == className }
            ?: WIDGET_ENTRIES.first { it.receiverClass == CellSenseWidget4x2Receiver::class.java }

    private data class WidgetRegistryEntry(
        val receiverClass: Class<out GlanceAppWidgetReceiver>,
        val widgetFactory: () -> androidx.glance.appwidget.GlanceAppWidget,
    )

    companion object {
        private const val TAG = "WidgetUpdateCoordinator"
        const val NORMAL_TICK_THROTTLE_MS = 45_000L
        const val PREVIEW_PUBLISH_INTERVAL_MS = 24 * 3_600_000L

        private val WIDGET_ENTRIES = listOf(
            WidgetRegistryEntry(CellSenseWidget4x1Receiver::class.java) { CellSenseWidget4x1() },
            WidgetRegistryEntry(CellSenseWidget2x2Receiver::class.java) { CellSenseWidget2x2() },
            WidgetRegistryEntry(CellSenseWidget4x2Receiver::class.java) { CellSenseWidget4x2() },
            WidgetRegistryEntry(CellSenseWidget2x3Receiver::class.java) { CellSenseWidget2x3() },
            WidgetRegistryEntry(CellSenseWidget4x4HealthReceiver::class.java) { CellSenseWidget4x4Health() },
            WidgetRegistryEntry(CellSenseWidget4x4UsageReceiver::class.java) { CellSenseWidget4x4Usage() },
        )

        internal fun shouldPushUpdate(
            snapshot: BatterySnapshot,
            force: Boolean,
            lastPushMs: Long,
            lastLevelPct: Int,
            lastStatus: ChargeStatus?,
            lastScreenOn: Boolean?,
        ): Boolean {
            if (force || lastPushMs == 0L) return true
            val statusChanged = lastStatus != null && lastStatus != snapshot.status
            val screenJustTurnedOn = lastScreenOn == false && snapshot.isScreenOn
            val levelChanged = lastLevelPct >= 0 && lastLevelPct != snapshot.levelPercent

            if (statusChanged || screenJustTurnedOn) return true
            if (!snapshot.isScreenOn) return false
            if (levelChanged) return true
            return (snapshot.timestampMs - lastPushMs) >= NORMAL_TICK_THROTTLE_MS
        }
    }
}
