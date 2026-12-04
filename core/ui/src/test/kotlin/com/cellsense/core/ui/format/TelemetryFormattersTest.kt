package com.cellsense.core.ui.format

import com.cellsense.core.model.TemperatureUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class TelemetryFormattersTest {

    @Test
    fun `formatTemperature formats Celsius and Fahrenheit accurately`() {
        assertEquals("34.6 °C", TelemetryFormatters.formatTemperature(34.6f, TemperatureUnit.CELSIUS))
        assertEquals("94.3 °F", TelemetryFormatters.formatTemperature(34.6f, TemperatureUnit.FAHRENHEIT))
        assertEquals("35°", TelemetryFormatters.formatTemperatureCompact(34.6f, TemperatureUnit.CELSIUS))
    }

    @Test
    fun `formatVoltage and Current preserve laboratory sign and precision`() {
        assertEquals("4,020 mV", TelemetryFormatters.formatVoltageMv(4020))
        assertEquals("4.02 V", TelemetryFormatters.formatVoltageVWithUnit(4020))
        assertEquals("+2,350 mA", TelemetryFormatters.formatCurrentMa(2350))
        assertEquals("−680 mA", TelemetryFormatters.formatCurrentMa(-680))
        assertEquals("0 mA", TelemetryFormatters.formatCurrentMa(0))
    }

    @Test
    fun `formatDurationMinutes formats days, hours, and minutes cleanly`() {
        assertEquals("1 d 6 h", TelemetryFormatters.formatDurationMinutes(30 * 60L))
        assertEquals("7 h 40 m", TelemetryFormatters.formatDurationMinutes(7 * 60 + 40L))
        assertEquals("35 m", TelemetryFormatters.formatDurationMinutes(35L))
    }
}
