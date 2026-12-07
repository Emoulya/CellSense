package com.cellsense.app

import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.ThemePreference

internal sealed interface AppearanceTransitionDecision {
    data object NoOp : AppearanceTransitionDecision
    data class ApplyThemeDirectly(val target: ThemePreference) : AppearanceTransitionDecision
    data class ShowLanguageLoader(
        val target: AppLanguage,
        val isDarkBackdrop: Boolean,
    ) : AppearanceTransitionDecision

    data class ShowThemeLoader(
        val target: ThemePreference,
        val isDarkBackdrop: Boolean,
    ) : AppearanceTransitionDecision
}

internal object AppearanceTransitionPolicy {

    fun decideLanguageChange(
        currentLanguage: AppLanguage,
        targetLanguage: AppLanguage,
        currentIsDark: Boolean,
        isTransitionActive: Boolean,
    ): AppearanceTransitionDecision {
        if (targetLanguage == currentLanguage || isTransitionActive) {
            return AppearanceTransitionDecision.NoOp
        }
        return AppearanceTransitionDecision.ShowLanguageLoader(
            target = targetLanguage,
            isDarkBackdrop = currentIsDark,
        )
    }

    fun decideThemeChange(
        currentTheme: ThemePreference,
        targetTheme: ThemePreference,
        currentIsDark: Boolean,
        systemIsDark: Boolean,
        isTransitionActive: Boolean,
    ): AppearanceTransitionDecision {
        if (targetTheme == currentTheme || isTransitionActive) {
            return AppearanceTransitionDecision.NoOp
        }
        val targetIsDark = when (targetTheme) {
            ThemePreference.DARK -> true
            ThemePreference.LIGHT -> false
            ThemePreference.SYSTEM -> systemIsDark
        }
        return if (targetIsDark != currentIsDark) {
            AppearanceTransitionDecision.ShowThemeLoader(
                target = targetTheme,
                isDarkBackdrop = targetIsDark,
            )
        } else {
            AppearanceTransitionDecision.ApplyThemeDirectly(targetTheme)
        }
    }
}
