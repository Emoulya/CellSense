package com.cellsense.feature.widget.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cellsense.feature.widget.model.WidgetBackgroundStyle
import com.cellsense.feature.widget.model.WidgetDashboardFooterMode
import com.cellsense.feature.widget.model.WidgetInstanceConfig
import com.cellsense.feature.widget.model.WidgetThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.widgetConfigDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cellsense_widget_config",
)

@Singleton
class WidgetPreferencesStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private fun themeKey(id: Int) = stringPreferencesKey("widget_${id}_theme")
    private fun bgKey(id: Int) = stringPreferencesKey("widget_${id}_bg")
    private fun footerKey(id: Int) = stringPreferencesKey("widget_${id}_footer")
    private val lastPreviewPublishKey = longPreferencesKey("last_preview_publish_ms")

    private suspend fun readSafe(): Preferences = safeDataFlow().first()

    private fun safeDataFlow(): Flow<Preferences> = context.widgetConfigDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    fun observeConfig(appWidgetId: Int): Flow<WidgetInstanceConfig> =
        safeDataFlow()
            .map { prefs -> parseConfig(prefs, appWidgetId) }
            .distinctUntilChanged()

    suspend fun getConfig(appWidgetId: Int): WidgetInstanceConfig =
        parseConfig(readSafe(), appWidgetId)

    private fun parseConfig(prefs: Preferences, appWidgetId: Int): WidgetInstanceConfig {
        val theme = prefs[themeKey(appWidgetId)]?.let { raw ->
            WidgetThemeMode.entries.firstOrNull { it.name == raw }
        } ?: WidgetThemeMode.FOLLOW_APP

        val bg = prefs[bgKey(appWidgetId)]?.let { raw ->
            WidgetBackgroundStyle.entries.firstOrNull { it.name == raw }
        } ?: WidgetBackgroundStyle.SOLID

        val footer = prefs[footerKey(appWidgetId)]?.let { raw ->
            WidgetDashboardFooterMode.entries.firstOrNull { it.name == raw }
        }

        return WidgetInstanceConfig(
            themeMode = theme,
            backgroundStyle = bg,
            footerMode = footer,
        )
    }

    suspend fun saveConfig(
        appWidgetId: Int,
        config: WidgetInstanceConfig,
    ) {
        safeEdit { prefs ->
            prefs[themeKey(appWidgetId)] = config.themeMode.name
            prefs[bgKey(appWidgetId)] = config.backgroundStyle.name
            if (config.footerMode != null) {
                prefs[footerKey(appWidgetId)] = config.footerMode.name
            } else {
                prefs.remove(footerKey(appWidgetId))
            }
        }
    }

    suspend fun deleteConfig(appWidgetId: Int) {
        safeEdit { prefs ->
            prefs.remove(themeKey(appWidgetId))
            prefs.remove(bgKey(appWidgetId))
            prefs.remove(footerKey(appWidgetId))
        }
    }

    suspend fun getLastPreviewPublishMs(): Long = readSafe()[lastPreviewPublishKey] ?: 0L

    suspend fun setLastPreviewPublishMs(timestampMs: Long) {
        safeEdit { prefs ->
            prefs[lastPreviewPublishKey] = timestampMs
        }
    }

    private suspend inline fun safeEdit(crossinline transform: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        try {
            context.widgetConfigDataStore.edit { transform(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            // Avoid crashing widget lifecycle callbacks on transient storage failures.
        }
    }
}
