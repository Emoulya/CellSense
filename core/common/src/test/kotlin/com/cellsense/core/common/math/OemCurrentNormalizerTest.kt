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
}
