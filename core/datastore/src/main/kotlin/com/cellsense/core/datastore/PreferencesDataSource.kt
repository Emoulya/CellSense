package com.cellsense.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.CurrentPolarityMode
import com.cellsense.core.model.CurrentScaleMode
import com.cellsense.core.model.DeviceCalibration
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.UserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PreferencesDataSource @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("app_language")
        val TEMP_UNIT = stringPreferencesKey("temp_unit")
        val THEME = stringPreferencesKey("theme_preference")
        val BACKGROUND_MONITOR = booleanPreferencesKey("background_monitor_enabled")
        val DESIGN_CAP_OVERRIDE = intPreferencesKey("design_cap_override_mah")
        val DETECTED_DESIGN_CAP = intPreferencesKey("detected_design_cap_mah")
        val DUAL_CELL_MULTIPLIER = intPreferencesKey("dual_cell_multiplier")
        val CURRENT_SCALE_MODE = stringPreferencesKey("current_scale_mode")
        val CURRENT_POLARITY_MODE = stringPreferencesKey("current_polarity_mode")
        val ACCUMULATED_CHARGED_MAH = doublePreferencesKey("accumulated_charged_mah")
        val CYCLES_SEEDED = booleanPreferencesKey("cycles_seeded_from_db")
        val NOTIFICATION_PERMISSION_REQUESTED = booleanPreferencesKey("notification_permission_requested")
        val BATTERY_OPT_ALERT_DISMISSED = booleanPreferencesKey("battery_opt_alert_dismissed")
    }

    private val safePreferencesFlow: Flow<Preferences> = dataStore.data.catch { exception ->
        if (exception is IOException) {
            emit(emptyPreferences())
        } else {
            throw exception
        }
    }

    val userPreferences: Flow<UserPreferences> = safePreferencesFlow.map { prefs ->
        val language = prefs[Keys.LANGUAGE]?.let { name ->
            AppLanguage.entries.firstOrNull { it.name == name }
        } ?: AppLanguage.fromSystemDefault()

        val tempUnit = prefs[Keys.TEMP_UNIT]?.let { name ->
            TemperatureUnit.entries.firstOrNull { it.name == name }
        } ?: TemperatureUnit.CELSIUS

        val theme = prefs[Keys.THEME]?.let { name ->
            ThemePreference.entries.firstOrNull { it.name == name }
        } ?: ThemePreference.SYSTEM

        val scaleMode = prefs[Keys.CURRENT_SCALE_MODE]?.let { name ->
            CurrentScaleMode.entries.firstOrNull { it.name == name }
        } ?: CurrentScaleMode.AUTO

        val polarityMode = prefs[Keys.CURRENT_POLARITY_MODE]?.let { name ->
            CurrentPolarityMode.entries.firstOrNull { it.name == name }
        } ?: CurrentPolarityMode.AUTO

        val overrideMah = prefs[Keys.DESIGN_CAP_OVERRIDE]?.takeIf { it in 500..20_000 }
        val detectedMah = prefs[Keys.DETECTED_DESIGN_CAP]?.takeIf { it in 500..20_000 }
        val multiplier = (prefs[Keys.DUAL_CELL_MULTIPLIER] ?: 1).coerceIn(1, 2)

        UserPreferences(
            language = language,
            temperatureUnit = tempUnit,
            theme = theme,
            isBackgroundMonitorEnabled = prefs[Keys.BACKGROUND_MONITOR] ?: true,
            calibration = DeviceCalibration(
                designCapacityOverrideMah = overrideMah,
                detectedDesignCapacityMah = detectedMah,
                dualCellMultiplier = multiplier,
                currentScaleMode = scaleMode,
                currentPolarityMode = polarityMode,
            ),
        )
    }

    val accumulatedChargedMah: Flow<Double> = safePreferencesFlow.map { prefs ->
        (prefs[Keys.ACCUMULATED_CHARGED_MAH] ?: 0.0).coerceAtLeast(0.0)
    }

    val hasRequestedNotificationPermission: Flow<Boolean> = safePreferencesFlow.map { prefs ->
        prefs[Keys.NOTIFICATION_PERMISSION_REQUESTED] == true
    }

    val hasDismissedBatteryOptimizationAlert: Flow<Boolean> = safePreferencesFlow.map { prefs ->
        prefs[Keys.BATTERY_OPT_ALERT_DISMISSED] == true
    }

    suspend fun setLanguage(language: AppLanguage) {
        safeEdit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setTemperatureUnit(unit: TemperatureUnit) {
        safeEdit { it[Keys.TEMP_UNIT] = unit.name }
    }

    suspend fun setTheme(theme: ThemePreference) {
        safeEdit { it[Keys.THEME] = theme.name }
    }

    suspend fun setBackgroundMonitorEnabled(enabled: Boolean) {
        safeEdit { it[Keys.BACKGROUND_MONITOR] = enabled }
    }

    suspend fun setDesignCapacityOverride(mah: Int?) {
        safeEdit { prefs ->
            if (mah == null || mah <= 0) {
                prefs.remove(Keys.DESIGN_CAP_OVERRIDE)
            } else {
                prefs[Keys.DESIGN_CAP_OVERRIDE] = mah.coerceIn(500, 20_000)
            }
        }
    }

    suspend fun setDetectedDesignCapacity(mah: Int) {
        if (mah <= 0) return
        safeEdit { it[Keys.DETECTED_DESIGN_CAP] = mah.coerceIn(500, 20_000) }
    }

    suspend fun setDualCellMultiplier(multiplier: Int) {
        safeEdit { it[Keys.DUAL_CELL_MULTIPLIER] = multiplier.coerceIn(1, 2) }
    }

    suspend fun setCurrentScaleMode(mode: CurrentScaleMode) {
        safeEdit { it[Keys.CURRENT_SCALE_MODE] = mode.name }
    }

    suspend fun setCurrentPolarityMode(mode: CurrentPolarityMode) {
        safeEdit { it[Keys.CURRENT_POLARITY_MODE] = mode.name }
    }

    suspend fun addChargedMah(deltaMah: Double) {
        if (deltaMah <= 0.0) return
        safeEdit { prefs ->
            val current = (prefs[Keys.ACCUMULATED_CHARGED_MAH] ?: 0.0).coerceAtLeast(0.0)
            prefs[Keys.ACCUMULATED_CHARGED_MAH] = current + deltaMah
        }
    }

    suspend fun markNotificationPermissionRequested() {
        safeEdit { it[Keys.NOTIFICATION_PERMISSION_REQUESTED] = true }
    }

    suspend fun setBatteryOptimizationAlertDismissed(dismissed: Boolean) {
        safeEdit { it[Keys.BATTERY_OPT_ALERT_DISMISSED] = dismissed }
    }

    suspend fun seedAccumulatedChargedMahIfNeeded(historicalClosedMah: Double) {
        safeEdit { prefs ->
            if (prefs[Keys.CYCLES_SEEDED] != true) {
                val current = (prefs[Keys.ACCUMULATED_CHARGED_MAH] ?: 0.0).coerceAtLeast(0.0)
                prefs[Keys.ACCUMULATED_CHARGED_MAH] = current + historicalClosedMah.coerceAtLeast(0.0)
                prefs[Keys.CYCLES_SEEDED] = true
            }
        }
    }

    private suspend inline fun safeEdit(crossinline transform: (MutablePreferences) -> Unit) {
        try {
            dataStore.edit { transform(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            // Avoid crashing callers on transient storage failures.
        }
    }
}
