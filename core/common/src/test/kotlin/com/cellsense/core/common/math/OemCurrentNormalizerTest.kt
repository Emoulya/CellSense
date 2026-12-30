package com.cellsense.core.common.math

import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.CurrentPolarityMode
import com.cellsense.core.model.CurrentScaleMode
import com.cellsense.core.model.DeviceCalibration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OemCurrentNormalizerTest {

    private val defaultCalibration = DeviceCalibration()

    @Test
    fun `standard Pixel or Xiaomi microamp reading preserves scale and computes wattage`() {
        val result = OemCurrentNormalizer.normalize(
            rawCurrentNow = 2_350_000L,
            voltageMv = 4_180,
            status = ChargeStatus.CHARGING,
            isScreenOn = true,
            calibration = defaultCalibration,
            manufacturer = "Xiaomi",
        )
        assertFalse(result.detectedMilliampsQuirk)
        assertEquals(2_350_000L, result.currentUa)
        assertEquals(9_823, result.powerMw)
    }

    @Test
    fun `Samsung milliamp quirk while charging scales up to microamps`() {
        val result = OemCurrentNormalizer.normalize(
            rawCurrentNow = 2_350L,
            voltageMv = 4_180,
            status = ChargeStatus.CHARGING,
            isScreenOn = true,
            calibration = defaultCalibration,
            manufacturer = "samsung",
            levelPercent = 50,
        )
        assertTrue(result.detectedMilliampsQuirk)
        assertEquals(2_350_000L, result.currentUa)
        assertEquals(9_823, result.powerMw)
    }

    @Test
    fun `near-full trickle current in microamps is not falsely multiplied`() {
        val result = OemCurrentNormalizer.normalize(
            rawCurrentNow = 10_000L,
            voltageMv = 4_306,
            status = ChargeStatus.CHARGING,
            isScreenOn = true,
            calibration = defaultCalibration,
            manufacturer = "Xiaomi",
            levelPercent = 100,
        )
        assertFalse(result.detectedMilliampsQuirk)
        assertEquals(10_000L, result.currentUa)
        assertEquals(43, result.powerMw)
    }

    @Test
    fun `inverted firmware polarity while discharging normalizes to negative`() {
        val result = OemCurrentNormalizer.normalize(
            rawCurrentNow = 680_000L,
            voltageMv = 3_890,
            status = ChargeStatus.DISCHARGING,
            isScreenOn = true,
            calibration = defaultCalibration,
        )
        assertEquals(-680_000L, result.currentUa)
        assertEquals(-2_645, result.powerMw)
    }

    @Test
    fun `dual cell multiplier doubles measured current and power`() {
        val cal = DeviceCalibration(
            dualCellMultiplier = 2,
            currentScaleMode = CurrentScaleMode.MICROAMPS,
            currentPolarityMode = CurrentPolarityMode.STANDARD,
        )
        val result = OemCurrentNormalizer.normalize(
            rawCurrentNow = 2_500_000L,
            voltageMv = 4_200,
            status = ChargeStatus.CHARGING,
            isScreenOn = false,
            calibration = cal,
        )
        assertEquals(5_000_000L, result.currentUa)
        assertEquals(21_000, result.powerMw)
    }

    @Test
    fun `sentinel invalid raw values yield zero safely`() {
        val result = OemCurrentNormalizer.normalize(
            rawCurrentNow = Long.MIN_VALUE,
            voltageMv = 4_000,
            status = ChargeStatus.DISCHARGING,
            isScreenOn = false,
            calibration = defaultCalibration,
        )
        assertEquals(0L, result.currentUa)
        assertEquals(0, result.powerMw)
    }

    @Test
    fun `coulomb proved milliamp quirk persists for subsequent idle readings but guards huge values`() {
        val active = OemCurrentNormalizer.normalize(
            rawCurrentNow = 450L,
            voltageMv = 3_900,
            status = ChargeStatus.DISCHARGING,
            isScreenOn = true,
            calibration = defaultCalibration,
            coulombDeltaReferenceUa = -460_000L,
            manufacturer = "Xiaomi",
            levelPercent = 60,
        )
        assertTrue(active.detectedMilliampsQuirk)
        assertTrue(active.provedByCoulomb)
        assertEquals(-450_000L, active.currentUa)

        val idle = OemCurrentNormalizer.normalize(
            rawCurrentNow = 45L,
            voltageMv = 3_900,
            status = ChargeStatus.DISCHARGING,
            isScreenOn = false,
            calibration = defaultCalibration,
            coulombDeltaReferenceUa = null,
            manufacturer = "Xiaomi",
            levelPercent = 60,
            rememberedMilliampsQuirk = active.provedByCoulomb,
        )
        assertTrue(idle.detectedMilliampsQuirk)
        assertEquals(-45_000L, idle.currentUa)

        val samsungHeuristic = OemCurrentNormalizer.normalize(
            rawCurrentNow = 1_500L,
            voltageMv = 4_000,
            status = ChargeStatus.CHARGING,
            isScreenOn = true,
            calibration = defaultCalibration,
            manufacturer = "samsung",
            levelPercent = 50,
        )
        assertTrue(samsungHeuristic.detectedMilliampsQuirk)
        assertFalse(samsungHeuristic.provedByCoulomb)

        val microampGuard = OemCurrentNormalizer.normalize(
            rawCurrentNow = 400_000L,
            voltageMv = 3_900,
            status = ChargeStatus.DISCHARGING,
            isScreenOn = true,
            calibration = defaultCalibration,
            manufacturer = "Xiaomi",
            levelPercent = 60,
            rememberedMilliampsQuirk = true,
        )
        assertFalse(microampGuard.detectedMilliampsQuirk)
        assertEquals(-400_000L, microampGuard.currentUa)
    }

    @Test
    fun `near full keeps Samsung and remembered mA scaling while blocking new Coulomb proof`() {
        val samsungNearFull = OemCurrentNormalizer.normalize(
            rawCurrentNow = 1_500L,
            voltageMv = 4_350,
            status = ChargeStatus.CHARGING,
            isScreenOn = true,
            calibration = defaultCalibration,
            coulombDeltaReferenceUa = 1_500_000L,
            manufacturer = "samsung",
            levelPercent = 98,
        )
        assertTrue(samsungNearFull.detectedMilliampsQuirk)
        assertFalse(samsungNearFull.provedByCoulomb)
        assertEquals(1_500_000L, samsungNearFull.currentUa)

        val rememberedAtFull = OemCurrentNormalizer.normalize(
            rawCurrentNow = 1_500L,
            voltageMv = 4_350,
            status = ChargeStatus.FULL,
            isScreenOn = false,
            calibration = defaultCalibration,
            coulombDeltaReferenceUa = 1_500_000L,
            manufacturer = "Xiaomi",
            levelPercent = 100,
            rememberedMilliampsQuirk = true,
        )
        assertTrue(rememberedAtFull.detectedMilliampsQuirk)
        assertFalse(rememberedAtFull.provedByCoulomb)
        assertEquals(1_500_000L, rememberedAtFull.currentUa)
    }
}
