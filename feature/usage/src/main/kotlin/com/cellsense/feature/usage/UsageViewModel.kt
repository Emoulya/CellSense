package com.cellsense.feature.usage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.designsystem.components.DailyBarEntry
import com.cellsense.core.domain.usecase.ObserveUsageDashboardUseCase
import com.cellsense.core.domain.usecase.ObserveUserPreferencesUseCase
import com.cellsense.core.domain.usecase.UsageDashboardFeed
import com.cellsense.core.model.UsageSortMode
import com.cellsense.core.ui.format.TelemetryFormatters
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class UsageViewModel @Inject constructor(
    observeUsageDashboard: ObserveUsageDashboardUseCase,
    observeUserPreferences: ObserveUserPreferencesUseCase,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val uiState: StateFlow<UsageUiState> field = MutableStateFlow(UsageUiState())

    private val sortMode = MutableStateFlow(UsageSortMode.BY_BATTERY)
    private val selectedDayIndex = MutableStateFlow(6)
    private val showAllApps = MutableStateFlow(false)
    private val refreshTick = MutableStateFlow(0)

    init {
        val dashboardFlow = combine(sortMode, refreshTick) { mode, _ -> mode }
            .flatMapLatest { mode -> observeUsageDashboard(mode) }

        combine(
            dashboardFlow,
            sortMode,
            selectedDayIndex,
            showAllApps,
            observeUserPreferences(),
        ) { feed, mode, selectedIdx, expandAll, prefs ->
            buildUiState(
                feed = feed,
                sortMode = mode,
                selectedIdx = selectedIdx,
                expandAll = expandAll,
                languageTag = prefs.language.tag,
            )
        }
            .flowOn(defaultDispatcher)
            .onEach { next -> uiState.value = next }
            .launchIn(viewModelScope)
    }

    fun selectDay(index: Int) {
        selectedDayIndex.value = index
    }

    fun selectSortMode(mode: UsageSortMode) {
        sortMode.value = mode
    }

    fun toggleShowAllApps() {
        showAllApps.value = !showAllApps.value
    }

    fun refreshPermission() {
        refreshTick.value += 1
    }

    private fun buildUiState(
        feed: UsageDashboardFeed,
        sortMode: UsageSortMode,
        selectedIdx: Int,
        expandAll: Boolean,
        languageTag: String,
    ): UsageUiState {
        val locale = Locale.forLanguageTag(languageTag)
        val today = LocalDate.now()
        val dailyEntries = feed.dailyScreenUsage.takeLast(7)
        val maxMs = dailyEntries.maxOfOrNull { it.screenOnMs }?.coerceAtLeast(60_000L) ?: 60_000L

        val bars = dailyEntries.mapIndexed { idx, entry ->
            val date = LocalDate.ofEpochDay(entry.epochDay)
            val shortLabel = date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale)
            val fullDay = if (date == today) {
                if (languageTag == "id") "Hari ini" else "Today"
            } else {
                date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
            }
            DailyBarEntry(
                dayLabel = fullDay,
                shortLabel = shortLabel,
                valueText = TelemetryFormatters.formatDurationMillis(entry.screenOnMs),
                fraction = (entry.screenOnMs.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f),
            )
        }.toImmutableList()

        val activeDays = dailyEntries.filter { it.screenOnMs > 0L }
        val avgScreenOnMs = if (activeDays.isNotEmpty()) {
            activeDays.sumOf { it.screenOnMs } / activeDays.size
        } else {
            0L
        }

        val clampedIdx = if (bars.isEmpty()) 0 else selectedIdx.coerceIn(0, bars.lastIndex)

        val maxMetric = when (sortMode) {
            UsageSortMode.BY_BATTERY -> feed.apps.maxOfOrNull { it.measuredMah }?.coerceAtLeast(1.0) ?: 1.0
            UsageSortMode.BY_TIME -> feed.apps.maxOfOrNull { it.foregroundMs.toDouble() }?.coerceAtLeast(1.0) ?: 1.0
        }

        val allAppRows = feed.apps.map { app ->
            val fraction = when (sortMode) {
                UsageSortMode.BY_BATTERY -> (app.measuredMah / maxMetric).toFloat().coerceIn(0.03f, 1f)
                UsageSortMode.BY_TIME -> (app.foregroundMs / maxMetric).toFloat().coerceIn(0.03f, 1f)
            }
            UsageAppRowUi(
                packageName = app.packageName,
                appLabel = app.appLabel,
                foregroundMs = app.foregroundMs,
                measuredMah = app.measuredMah.roundToInt(),
                progressFraction = fraction,
                isSystemOrBackground = app.isSystemOrBackground,
            )
        }

        val visibleApps = if (expandAll) allAppRows else allAppRows.take(COLLAPSED_APP_LIMIT)

        return UsageUiState(
            dailyAvgScreenOnMs = avgScreenOnMs,
            dailyBars = bars,
            selectedDayIndex = clampedIdx,
            sortMode = sortMode,
            apps = visibleApps.toImmutableList(),
            totalAppsCount = allAppRows.size,
            hasUsagePermission = feed.hasUsagePermission,
            showAllApps = expandAll,
        )
    }

    companion object {
        const val COLLAPSED_APP_LIMIT = 5
    }
}
