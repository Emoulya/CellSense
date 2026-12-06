package com.cellsense.feature.usage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.designsystem.components.DailyBarEntry
import com.cellsense.core.domain.usecase.ObserveUsageDashboardUseCase
import com.cellsense.core.domain.usecase.ObserveUserPreferencesUseCase
import com.cellsense.core.domain.usecase.UsageDashboardFeed
import com.cellsense.core.model.UsageSortMode
import com.cellsense.core.ui.format.TelemetryFormatters
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class UsageViewModel @Inject constructor(
    private val observeUsageDashboard: ObserveUsageDashboardUseCase,
    observeUserPreferences: ObserveUserPreferencesUseCase,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    @IoDispatcher val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val sortMode = MutableStateFlow(UsageSortMode.BY_BATTERY)
    private val selectedDayIndex = MutableStateFlow(6)
    private val periodScope = MutableStateFlow(UsagePeriodScope.SELECTED_DAY)
    private val showAllApps = MutableStateFlow(false)
    private val hasUsagePermission = MutableStateFlow(observeUsageDashboard.hasUsagePermission())

    init {
        if (hasUsagePermission.value) {
            viewModelScope.launch {
                observeUsageDashboard.refreshSystemUsage(days = 7)
            }
        }
    }

    private val queryTriggerFlow = combine(
        sortMode,
        selectedDayIndex,
        periodScope,
    ) { mode, dayIdx, scope ->
        val epochDay = if (scope == UsagePeriodScope.SEVEN_DAYS) {
            null
        } else {
            val clampedIdx = dayIdx.coerceIn(0, 6)
            LocalDate.now().toEpochDay() - (6 - clampedIdx)
        }
        mode to epochDay
    }

    val uiState: StateFlow<UsageUiState> = combine(
        queryTriggerFlow.flatMapLatest { (mode, epochDay) ->
            observeUsageDashboard(sortMode = mode, selectedEpochDay = epochDay)
        },
        sortMode,
        selectedDayIndex,
        periodScope,
        combine(observeUserPreferences(), hasUsagePermission, showAllApps, ::Triple),
    ) { feed, mode, selectedIdx, scope, (prefs, permissionGranted, expandAll) ->
        buildUiState(
            feed = feed,
            sortMode = mode,
            selectedIdx = selectedIdx,
            scope = scope,
            expandAll = expandAll,
            languageTag = prefs.language.tag,
            hasPermission = permissionGranted,
        )
    }
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
            initialValue = UsageUiState(hasUsagePermission = hasUsagePermission.value),
        )

    fun selectDay(index: Int) {
        selectedDayIndex.value = index
        periodScope.value = UsagePeriodScope.SELECTED_DAY
    }

    fun selectSortMode(mode: UsageSortMode) {
        sortMode.value = mode
    }

    fun selectPeriodScope(scope: UsagePeriodScope) {
        periodScope.value = scope
    }

    fun togglePeriodScope() {
        periodScope.value = if (periodScope.value == UsagePeriodScope.SELECTED_DAY) {
            UsagePeriodScope.SEVEN_DAYS
        } else {
            UsagePeriodScope.SELECTED_DAY
        }
    }

    fun toggleShowAllApps() {
        showAllApps.value = !showAllApps.value
    }

    fun refreshPermission() {
        val granted = observeUsageDashboard.hasUsagePermission()
        hasUsagePermission.value = granted
        if (granted) {
            viewModelScope.launch {
                observeUsageDashboard.refreshSystemUsage(days = 7)
            }
        }
    }

    private fun buildUiState(
        feed: UsageDashboardFeed,
        sortMode: UsageSortMode,
        selectedIdx: Int,
        scope: UsagePeriodScope,
        expandAll: Boolean,
        languageTag: String,
        hasPermission: Boolean,
    ): UsageUiState {
        val locale = Locale.forLanguageTag(languageTag)
        val today = LocalDate.now()
        val dateFmt = DateTimeFormatter.ofPattern("EEE, d MMM", locale)
        val dailyEntries = feed.dailyScreenUsage.takeLast(7)
        val maxMs = dailyEntries.maxOfOrNull { it.screenOnMs }?.coerceAtLeast(60_000L) ?: 60_000L

        val bars = dailyEntries.map { entry ->
            val date = LocalDate.ofEpochDay(entry.epochDay)
            val shortLabel = date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale)
            val fullDay = if (date == today) {
                if (languageTag == "id") "Hari ini" else "Today"
            } else {
                dateFmt.format(date)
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
        val selectedDayLabel = bars.getOrNull(clampedIdx)?.dayLabel.orEmpty()
        val selectedEntry = dailyEntries.getOrNull(clampedIdx)
        val selectedScreenOnMs = if (scope == UsagePeriodScope.SEVEN_DAYS) {
            dailyEntries.sumOf { it.screenOnMs }
        } else {
            selectedEntry?.screenOnMs ?: 0L
        }
        val selectedDrainMah = if (scope == UsagePeriodScope.SEVEN_DAYS) {
            dailyEntries.sumOf { it.totalDrainMah }.roundToInt()
        } else {
            (selectedEntry?.totalDrainMah ?: 0.0).roundToInt()
        }
        val activeAppsCount = feed.apps.count { !it.isSystemOrBackground && it.foregroundMs > 0L }

        val maxMah = feed.apps.maxOfOrNull { it.measuredMah }?.takeIf { it > 0.0 } ?: 1.0
        val maxAppMs = feed.apps.maxOfOrNull { it.foregroundMs.toDouble() }?.takeIf { it > 0.0 } ?: 1.0
        val totalUserScreenMs = feed.apps
            .sumOf { it.foregroundMs }
            .takeIf { it > 0L }
            ?: selectedScreenOnMs.takeIf { it > 0L }
            ?: 1L

        val allAppRows = feed.apps.map { app ->
            val fraction = when (sortMode) {
                UsageSortMode.BY_BATTERY -> if (app.measuredMah > 0.0) {
                    (app.measuredMah / maxMah).toFloat().coerceIn(0.03f, 1f)
                } else {
                    0f
                }
                UsageSortMode.BY_TIME -> if (app.foregroundMs > 0L) {
                    (app.foregroundMs / maxAppMs).toFloat().coerceIn(0.03f, 1f)
                } else {
                    0f
                }
            }
            val sharePct = ((app.foregroundMs.toDouble() / totalUserScreenMs.toDouble()) * 100.0)
                .roundToInt()
                .coerceIn(0, 100)
            UsageAppRowUi(
                packageName = app.packageName,
                appLabel = app.appLabel,
                foregroundMs = app.foregroundMs,
                measuredMah = app.measuredMah.roundToInt(),
                progressFraction = fraction,
                isSystemOrBackground = app.isSystemOrBackground,
                screenSharePercent = sharePct,
            )
        }

        val visibleApps = if (expandAll) allAppRows else allAppRows.take(COLLAPSED_APP_LIMIT)
        val hasAnyBarScreenOn = dailyEntries.any { it.screenOnMs > 0L }
        val barYLabels = if (hasAnyBarScreenOn) {
            persistentListOf(
                TelemetryFormatters.formatDurationCompact(maxMs),
                TelemetryFormatters.formatDurationCompact(maxMs / 2L),
                "0",
            )
        } else {
            persistentListOf()
        }

        return UsageUiState(
            dailyAvgScreenOnMs = avgScreenOnMs,
            selectedScreenOnMs = selectedScreenOnMs,
            selectedDrainMah = selectedDrainMah,
            activeAppsCount = activeAppsCount,
            dailyBars = bars,
            barYAxisLabels = barYLabels,
            selectedDayIndex = clampedIdx,
            periodScope = scope,
            selectedDayLabel = selectedDayLabel,
            sortMode = sortMode,
            apps = visibleApps.toImmutableList(),
            totalAppsCount = allAppRows.size,
            hasUsagePermission = hasPermission,
            showAllApps = expandAll,
        )
    }

    companion object {
        const val COLLAPSED_APP_LIMIT = 5
    }
}
