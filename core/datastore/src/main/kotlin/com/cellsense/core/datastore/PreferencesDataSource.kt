package com.cellsense.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.CurrentPolarityMode
import com.cellsense.core.model.CurrentScaleMode
import com.cellsense.core.model.DeviceCalibration
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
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
    }

    val userPreferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        val language = prefs[Keys.LANGUAGE]?.let { name ->
            AppLanguage.entries.firstOrNull { it.name == name }
        } ?: AppLanguage.ENGLISH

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

    suspend fun setLanguage(language: AppLanguage) {
        dataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setTemperatureUnit(unit: TemperatureUnit) {
        dataStore.edit { it[Keys.TEMP_UNIT] = unit.name }
    }

    suspend fun setTheme(theme: ThemePreference) {
        dataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setBackgroundMonitorEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.BACKGROUND_MONITOR] = enabled }
    }

    suspend fun setDesignCapacityOverride(mah: Int?) {
        dataStore.edit { prefs ->
            if (mah == null || mah <= 0) {
                prefs.remove(Keys.DESIGN_CAP_OVERRIDE)
            } else {
                prefs[Keys.DESIGN_CAP_OVERRIDE] = mah.coerceIn(500, 20_000)
            }
        }
    }

    suspend fun setDetectedDesignCapacity(mah: Int) {
        if (mah <= 0) return
        dataStore.edit { it[Keys.DETECTED_DESIGN_CAP] = mah.coerceIn(500, 20_000) }
    }

    suspend fun setDualCellMultiplier(multiplier: Int) {
        dataStore.edit { it[Keys.DUAL_CELL_MULTIPLIER] = multiplier.coerceIn(1, 2) }
    }

    suspend fun setCurrentScaleMode(mode: CurrentScaleMode) {
        dataStore.edit { it[Keys.CURRENT_SCALE_MODE] = mode.name }
    }

    suspend fun setCurrentPolarityMode(mode: CurrentPolarityMode) {
        dataStore.edit { it[Keys.CURRENT_POLARITY_MODE] = mode.name }
    }
}
