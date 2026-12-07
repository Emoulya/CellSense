package com.cellsense.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.cellsense.app.navigation.CellSenseAppShell
import com.cellsense.core.designsystem.components.CellSenseLoadingIndicator
import com.cellsense.core.designsystem.theme.CellSenseMotion
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.designsystem.theme.DarkCellSenseColors
import com.cellsense.core.designsystem.theme.LightCellSenseColors
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.TelemetryMonitorController
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.UserPreferences
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.cellsense.core.ui.R as UiR

private sealed interface PendingAppearanceTransition {
    val isDarkBackdrop: Boolean

    data class Language(
        val target: AppLanguage,
        override val isDarkBackdrop: Boolean,
    ) : PendingAppearanceTransition

    data class Theme(
        val target: ThemePreference,
        override val isDarkBackdrop: Boolean,
    ) : PendingAppearanceTransition
}

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var telemetryRepository: BatteryTelemetryRepository
    @Inject lateinit var monitorController: TelemetryMonitorController

    private var isPreferencesReady by mutableStateOf(false)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition { !isPreferencesReady }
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

            val scope = rememberCoroutineScope()
            var pendingTransition by remember { mutableStateOf<PendingAppearanceTransition?>(null) }
            var overlayVisible by remember { mutableStateOf(false) }

            LaunchedEffect(pendingTransition) {
                val transition = pendingTransition ?: return@LaunchedEffect
                val reducedMotion = runCatching {
                    Settings.Global.getFloat(
                        contentResolver,
                        Settings.Global.ANIMATOR_DURATION_SCALE,
                        1f,
                    ) == 0f
                }.getOrDefault(false)
                val fadeInMs = if (reducedMotion) 0L else 180L
                val holdMs = if (reducedMotion) 220L else 880L
                val fadeOutMs = if (reducedMotion) 0L else 220L

                withFrameNanos {}
                overlayVisible = true
                delay(fadeInMs + 20L)

                when (transition) {
                    is PendingAppearanceTransition.Language -> {
                        settingsRepository.setLanguage(transition.target)
                        val desired = LocaleListCompat.forLanguageTags(transition.target.tag)
                        val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
                        val normalizedCurrent = if (currentTags == "in") "id" else currentTags
                        if (normalizedCurrent != transition.target.tag) {
                            AppCompatDelegate.setApplicationLocales(desired)
                        }
                    }
                    is PendingAppearanceTransition.Theme -> {
                        settingsRepository.setTheme(transition.target)
                    }
                }

                delay(holdMs)
                overlayVisible = false
                delay(fadeOutMs + 20L)
                pendingTransition = null
            }

            val effectiveBarDark = pendingTransition?.let {
                if (overlayVisible) it.isDarkBackdrop else darkTheme
            } ?: darkTheme

            DisposableEffect(effectiveBarDark) {
                val barStyle = if (effectiveBarDark) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
                onDispose {}
            }

            CellSenseTheme(themeMode = themeMode) {
                val reducedMotion = CellSenseTheme.isReducedMotion
                Box(modifier = Modifier.fillMaxSize()) {
                    CellSenseAppShell(
                        isCharging = isCharging,
                        onSelectLanguageOverride = { targetLang ->
                            val decision = AppearanceTransitionPolicy.decideLanguageChange(
                                currentLanguage = activePrefs.language,
                                targetLanguage = targetLang,
                                currentIsDark = darkTheme,
                                isTransitionActive = pendingTransition != null,
                            )
                            if (decision is AppearanceTransitionDecision.ShowLanguageLoader) {
                                overlayVisible = false
                                pendingTransition = PendingAppearanceTransition.Language(
                                    target = decision.target,
                                    isDarkBackdrop = decision.isDarkBackdrop,
                                )
                            }
                        },
                        onSelectThemeOverride = { targetTheme ->
                            when (
                                val decision = AppearanceTransitionPolicy.decideThemeChange(
                                    currentTheme = activePrefs.theme,
                                    targetTheme = targetTheme,
                                    currentIsDark = darkTheme,
                                    systemIsDark = systemDark,
                                    isTransitionActive = pendingTransition != null,
                                )
                            ) {
                                is AppearanceTransitionDecision.ShowThemeLoader -> {
                                    overlayVisible = false
                                    pendingTransition = PendingAppearanceTransition.Theme(
                                        target = decision.target,
                                        isDarkBackdrop = decision.isDarkBackdrop,
                                    )
                                }
                                is AppearanceTransitionDecision.ApplyThemeDirectly -> {
                                    scope.launch { settingsRepository.setTheme(decision.target) }
                                }
                                is AppearanceTransitionDecision.ShowLanguageLoader,
                                AppearanceTransitionDecision.NoOp -> Unit
                            }
                        },
                    )

                    val activeTransition = pendingTransition
                    if (activeTransition != null) {
                        val overlayAlpha by animateFloatAsState(
                            targetValue = if (overlayVisible) 1f else 0f,
                            animationSpec = tween(
                                durationMillis = if (reducedMotion) 0 else if (overlayVisible) 180 else 220,
                                easing = CellSenseMotion.EaseOut,
                            ),
                            label = "AppearanceTransitionAlpha",
                        )
                        val backdropColor = if (activeTransition.isDarkBackdrop) {
                            DarkCellSenseColors.background
                        } else {
                            LightCellSenseColors.background
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = overlayAlpha }
                                .background(backdropColor)
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitPointerEvent()
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            CellSenseLoadingIndicator(
                                isDarkBackdrop = activeTransition.isDarkBackdrop,
                                accessibilityLabel = stringResource(UiR.string.cd_loading),
                                indicatorSize = 140.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}
