package com.cellsense.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.cellsense.app.navigation.CellSenseAppShell
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.TelemetryMonitorController
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.UserPreferences
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var telemetryRepository: BatteryTelemetryRepository
    @Inject lateinit var monitorController: TelemetryMonitorController

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                monitorController.setUiActive(true)
                try {
                    launch {
                        settingsRepository.userPreferences
                            .map { it.isBackgroundMonitorEnabled }
                            .distinctUntilChanged()
                            .collect { enabled ->
                                monitorController.syncMonitoringPreference(enabled)
                            }
                    }
                    launch {
                        settingsRepository.userPreferences
                            .map { it.language.tag }
                            .distinctUntilChanged()
                            .collect { tag ->
                                val desired = LocaleListCompat.forLanguageTags(tag)
                                val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
                                val normalizedCurrent = if (currentTags == "in") "id" else currentTags
                                if (normalizedCurrent != tag) {
                                    AppCompatDelegate.setApplicationLocales(desired)
                                }
                            }
                    }
                    kotlinx.coroutines.awaitCancellation()
                } finally {
                    monitorController.setUiActive(false)
                }
            }
        }

        setContent {
            val prefs by settingsRepository.userPreferences.collectAsStateWithLifecycle(
                initialValue = UserPreferences(),
            )
            val isChargingFlow = remember(telemetryRepository) {
                telemetryRepository.liveSnapshot
                    .map { it.isActivelyCharging }
                    .distinctUntilChanged()
            }
            val isCharging by isChargingFlow.collectAsStateWithLifecycle(initialValue = false)
            val themeMode = when (prefs.theme) {
                ThemePreference.SYSTEM -> CellSenseThemeMode.SYSTEM
                ThemePreference.DARK -> CellSenseThemeMode.DARK
                ThemePreference.LIGHT -> CellSenseThemeMode.LIGHT
            }
            CellSenseTheme(themeMode = themeMode) {
                CellSenseAppShell(
                    isCharging = isCharging,
                )
            }
        }
    }
}
