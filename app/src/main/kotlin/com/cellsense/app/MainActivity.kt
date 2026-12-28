package com.cellsense.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.cellsense.app.navigation.CellSenseAppShell
import com.cellsense.core.common.navigation.WidgetDeepLinkTarget
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.TelemetryMonitorController
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.UserPreferences
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var telemetryRepository: BatteryTelemetryRepository
    @Inject lateinit var monitorController: TelemetryMonitorController

    private var isPreferencesReady by mutableStateOf(false)
    private var pendingWidgetTarget by mutableStateOf<WidgetDeepLinkTarget?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition { !isPreferencesReady }
        super.onCreate(savedInstanceState)
        consumeWidgetDeepLink(intent)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            lifecycleScope.launch {
                val granted = ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted && !settingsRepository.hasRequestedNotificationPermission.first()) {
                    settingsRepository.markNotificationPermissionRequested()
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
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
                            .collect(::applyLocaleIfNeeded)
                    }
                    kotlinx.coroutines.awaitCancellation()
                } finally {
                    monitorController.setUiActive(false)
                }
            }
        }

        setContent {
            val prefs by settingsRepository.userPreferences.collectAsStateWithLifecycle(
                initialValue = null,
            )
            LaunchedEffect(Unit) {
                // Guarantee splash release even if DataStore cold-read is delayed.
                delay(350L)
                isPreferencesReady = true
            }
            LaunchedEffect(prefs != null) {
                if (prefs != null) {
                    isPreferencesReady = true
                }
            }
            val activePrefs = prefs ?: UserPreferences()
            val isChargingFlow = remember(telemetryRepository) {
                telemetryRepository.liveSnapshot
                    .map { it.isActivelyCharging }
                    .distinctUntilChanged()
            }
            val isCharging by isChargingFlow.collectAsStateWithLifecycle(initialValue = false)
            val themeMode = when (activePrefs.theme) {
                ThemePreference.SYSTEM -> CellSenseThemeMode.SYSTEM
                ThemePreference.DARK -> CellSenseThemeMode.DARK
                ThemePreference.LIGHT -> CellSenseThemeMode.LIGHT
            }
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                CellSenseThemeMode.SYSTEM -> systemDark
                CellSenseThemeMode.DARK -> true
                CellSenseThemeMode.LIGHT -> false
            }

            CellSenseTheme(themeMode = themeMode) {
                AppearanceTransitionHost(
                    currentLanguage = activePrefs.language,
                    currentTheme = activePrefs.theme,
                    darkTheme = darkTheme,
                    systemDark = systemDark,
                    reducedMotion = CellSenseTheme.isReducedMotion,
                    onApplyLanguage = { targetLang ->
                        settingsRepository.setLanguage(targetLang)
                        applyLocaleIfNeeded(targetLang.tag)
                    },
                    onApplyTheme = { targetTheme ->
                        settingsRepository.setTheme(targetTheme)
                    },
                    onEffectiveSystemBarsDarkChanged = { effectiveBarDark ->
                        val barStyle = if (effectiveBarDark) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        }
                        enableEdgeToEdge(
                            statusBarStyle = barStyle,
                            navigationBarStyle = barStyle,
                        )
                    },
                ) { requestLanguageChange, requestThemeChange ->
                    CellSenseAppShell(
                        isCharging = isCharging,
                        pendingDeepLinkTarget = pendingWidgetTarget,
                        onDeepLinkConsumed = { pendingWidgetTarget = null },
                        onSelectLanguageOverride = requestLanguageChange,
                        onSelectThemeOverride = requestThemeChange,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeWidgetDeepLink(intent)
    }

    private fun consumeWidgetDeepLink(intent: Intent?) {
        if (intent?.action != WidgetDeepLinkTarget.ACTION_OPEN_WIDGET_ROUTE) return
        val target = WidgetDeepLinkTarget.fromWireKey(
            intent.getStringExtra(WidgetDeepLinkTarget.EXTRA_WIDGET_ROUTE),
        ) ?: return
        pendingWidgetTarget = target
        intent.removeExtra(WidgetDeepLinkTarget.EXTRA_WIDGET_ROUTE)
    }

    private fun applyLocaleIfNeeded(tag: String) {
        val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val normalizedCurrent = if (currentTags == "in") "id" else currentTags
        if (normalizedCurrent != tag) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
        }
    }
}
