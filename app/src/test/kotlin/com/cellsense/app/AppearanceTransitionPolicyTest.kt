package com.cellsense.app

import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.ThemePreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTransitionPolicyTest {

    @Test
    fun `language change uses active theme backdrop and ignores redundant taps`() {
        val idToEnDark = AppearanceTransitionPolicy.decideLanguageChange(
            currentLanguage = AppLanguage.INDONESIAN,
            targetLanguage = AppLanguage.ENGLISH,
            currentIsDark = true,
            isTransitionActive = false,
        ) as AppearanceTransitionDecision.ShowLanguageLoader
        assertEquals(AppLanguage.ENGLISH, idToEnDark.target)
        assertTrue(idToEnDark.isDarkBackdrop)

        val enToIdLight = AppearanceTransitionPolicy.decideLanguageChange(
            currentLanguage = AppLanguage.ENGLISH,
            targetLanguage = AppLanguage.INDONESIAN,
            currentIsDark = false,
            isTransitionActive = false,
        ) as AppearanceTransitionDecision.ShowLanguageLoader
        assertEquals(AppLanguage.INDONESIAN, enToIdLight.target)
        assertFalse(enToIdLight.isDarkBackdrop)

        assertEquals(
            AppearanceTransitionDecision.NoOp,
            AppearanceTransitionPolicy.decideLanguageChange(
                currentLanguage = AppLanguage.ENGLISH,
                targetLanguage = AppLanguage.ENGLISH,
                currentIsDark = true,
                isTransitionActive = false,
            ),
        )
    }

    @Test
    fun `theme change picks bgLight for dark-to-light and bgDark for light-to-dark`() {
        val darkToLight = AppearanceTransitionPolicy.decideThemeChange(
            currentTheme = ThemePreference.DARK,
            targetTheme = ThemePreference.LIGHT,
            currentIsDark = true,
            systemIsDark = true,
            isTransitionActive = false,
        ) as AppearanceTransitionDecision.ShowThemeLoader
        assertFalse(darkToLight.isDarkBackdrop)

        val lightToDark = AppearanceTransitionPolicy.decideThemeChange(
            currentTheme = ThemePreference.LIGHT,
            targetTheme = ThemePreference.DARK,
            currentIsDark = false,
            systemIsDark = false,
            isTransitionActive = false,
        ) as AppearanceTransitionDecision.ShowThemeLoader
        assertTrue(lightToDark.isDarkBackdrop)

        // Switching Dark -> System when OS is Light triggers bgLight loader
        val darkToSystemLight = AppearanceTransitionPolicy.decideThemeChange(
            currentTheme = ThemePreference.DARK,
            targetTheme = ThemePreference.SYSTEM,
            currentIsDark = true,
            systemIsDark = false,
            isTransitionActive = false,
        ) as AppearanceTransitionDecision.ShowThemeLoader
        assertFalse(darkToSystemLight.isDarkBackdrop)

        // Switching Dark -> System when OS is already Dark applies directly without unnecessary overlay
        val darkToSystemSame = AppearanceTransitionPolicy.decideThemeChange(
            currentTheme = ThemePreference.DARK,
            targetTheme = ThemePreference.SYSTEM,
            currentIsDark = true,
            systemIsDark = true,
            isTransitionActive = false,
        )
        assertEquals(AppearanceTransitionDecision.ApplyThemeDirectly(ThemePreference.SYSTEM), darkToSystemSame)
    }
}
