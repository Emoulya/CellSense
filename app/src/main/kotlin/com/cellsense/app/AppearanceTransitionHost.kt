package com.cellsense.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cellsense.core.designsystem.components.CellSenseLoadingIndicator
import com.cellsense.core.designsystem.theme.CellSenseMotion
import com.cellsense.core.designsystem.theme.DarkCellSenseColors
import com.cellsense.core.designsystem.theme.LightCellSenseColors
import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.ThemePreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

@Composable
internal fun AppearanceTransitionHost(
    currentLanguage: AppLanguage,
    currentTheme: ThemePreference,
    darkTheme: Boolean,
    systemDark: Boolean,
    reducedMotion: Boolean,
    onApplyLanguage: suspend (AppLanguage) -> Unit,
    onApplyTheme: suspend (ThemePreference) -> Unit,
    onEffectiveSystemBarsDarkChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    holdDurationMs: Long = 880L,
    content: @Composable (
        onRequestLanguageChange: (AppLanguage) -> Unit,
        onRequestThemeChange: (ThemePreference) -> Unit,
    ) -> Unit,
) {
    val latestLanguage by rememberUpdatedState(currentLanguage)
    val latestTheme by rememberUpdatedState(currentTheme)
    val latestDarkTheme by rememberUpdatedState(darkTheme)
    val latestSystemDark by rememberUpdatedState(systemDark)
    val latestReducedMotion by rememberUpdatedState(reducedMotion)
    val latestApplyLanguage by rememberUpdatedState(onApplyLanguage)
    val latestApplyTheme by rememberUpdatedState(onApplyTheme)
    val coroutineScope = rememberCoroutineScope()

    var pendingTransition by remember { mutableStateOf<PendingAppearanceTransition?>(null) }
    var overlayVisible by remember { mutableStateOf(false) }
    val latestPending by rememberUpdatedState(pendingTransition)

    LaunchedEffect(pendingTransition) {
        val transition = pendingTransition ?: return@LaunchedEffect
        val fastMode = latestReducedMotion
        val fadeInMs = if (fastMode) 0L else 180L
        val holdMs = if (fastMode) minOf(holdDurationMs, 220L) else holdDurationMs
        val fadeOutMs = if (fastMode) 0L else 220L

        withFrameNanos {}
        overlayVisible = true
        delay(fadeInMs + 20L)

        when (transition) {
            is PendingAppearanceTransition.Language -> latestApplyLanguage(transition.target)
            is PendingAppearanceTransition.Theme -> latestApplyTheme(transition.target)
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
        onEffectiveSystemBarsDarkChanged(effectiveBarDark)
        onDispose {}
    }

    val requestLanguageChange = remember<(AppLanguage) -> Unit> {
        { targetLang ->
            val decision = AppearanceTransitionPolicy.decideLanguageChange(
                currentLanguage = latestLanguage,
                targetLanguage = targetLang,
                currentIsDark = latestDarkTheme,
                isTransitionActive = latestPending != null,
            )
            if (decision is AppearanceTransitionDecision.ShowLanguageLoader) {
                overlayVisible = false
                pendingTransition = PendingAppearanceTransition.Language(
                    target = decision.target,
                    isDarkBackdrop = decision.isDarkBackdrop,
                )
            }
        }
    }

    val requestThemeChange = remember<(ThemePreference) -> Unit> {
        { targetTheme ->
            when (
                val decision = AppearanceTransitionPolicy.decideThemeChange(
                    currentTheme = latestTheme,
                    targetTheme = targetTheme,
                    currentIsDark = latestDarkTheme,
                    systemIsDark = latestSystemDark,
                    isTransitionActive = latestPending != null,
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
                    coroutineScope.launch { latestApplyTheme(decision.target) }
                }
                is AppearanceTransitionDecision.ShowLanguageLoader,
                AppearanceTransitionDecision.NoOp -> Unit
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        content(requestLanguageChange, requestThemeChange)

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
                    .testTag(
                        if (activeTransition.isDarkBackdrop) {
                            "transition_overlay_dark"
                        } else {
                            "transition_overlay_light"
                        },
                    )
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
