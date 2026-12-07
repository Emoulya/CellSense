package com.cellsense.core.ui.format

import com.cellsense.core.model.TemperatureUnit
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object TelemetryFormatters {

    private val integerFormatterLocal: ThreadLocal<NumberFormat> = ThreadLocal.withInitial {
        NumberFormat.getIntegerInstance(Locale.US)
    }

    private val integerFormatter: NumberFormat
        get() = integerFormatterLocal.get()!!

    fun celsiusToFahrenheit(celsius: Float): Float = (celsius * 9f / 5f) + 32f

    fun formatTemperature(
        celsius: Float,
        unit: TemperatureUnit,
        includeUnit: Boolean = true,
        decimals: Int = 1,
    ): String {
        val value = if (unit == TemperatureUnit.FAHRENHEIT) {
            celsiusToFahrenheit(celsius)
        } else {
            celsius
        }
        val formatted = String.format(Locale.US, "%.${decimals}f", value)
        if (!includeUnit) return formatted
        val suffix = if (unit == TemperatureUnit.FAHRENHEIT) "°F" else "°C"
        return "$formatted $suffix"
    }

    fun formatTemperatureCompact(
        celsius: Float,
        unit: TemperatureUnit,
    ): String {
        val value = if (unit == TemperatureUnit.FAHRENHEIT) {
            celsiusToFahrenheit(celsius)
        } else {
            celsius
        }
        return "${value.roundToInt()}°"
    }

    fun formatVoltageMv(millivolts: Int): String = "${integerFormatter.format(millivolts)} mV"

    fun formatVoltageV(millivolts: Int): String = String.format(Locale.US, "%.2f", millivolts / 1000f)

    fun formatVoltageVWithUnit(millivolts: Int): String = "${formatVoltageV(millivolts)} V"

    fun formatCurrentMa(
        milliamps: Int,
        signed: Boolean = true,
        includeUnit: Boolean = true,
    ): String {
        val prefix = when {
            !signed -> ""
            milliamps > 0 -> "+"
            milliamps < 0 -> "−"
            else -> ""
        }
        val magnitude = integerFormatter.format(abs(milliamps))
        return if (includeUnit) "$prefix$magnitude mA" else "$prefix$magnitude"
    }

    fun formatPowerWatts(
        watts: Float,
        includeUnit: Boolean = true,
    ): String {
        val formatted = String.format(Locale.US, "%.1f", abs(watts))
        return if (includeUnit) "$formatted W" else formatted
    }

    fun formatCapacityMah(
        mah: Int,
        includeUnit: Boolean = true,
    ): String {
        val formatted = integerFormatter.format(mah)
        return if (includeUnit) "$formatted mAh" else formatted
    }

    fun formatSignedRate(
        value: Float,
        decimals: Int = 1,
    ): String {
        val sign = when {
            value > 0.005f -> "+"
            value < -0.005f -> "−"
            else -> ""
        }
        return "$sign${String.format(Locale.US, "%.${decimals}f", abs(value))}"
    }

    fun formatDurationMinutes(totalMinutes: Long): String {
        val mins = totalMinutes.coerceAtLeast(0L)
        val days = mins / (24 * 60)
        val hours = (mins % (24 * 60)) / 60
        val remMins = mins % 60
        return when {
            days > 0 -> "${days} d ${hours} h"
            hours > 0 && remMins > 0 -> "${hours} h ${remMins} m"
            hours > 0 -> "${hours} h"
            else -> "${remMins} m"
        }
    }

    fun formatDurationMillis(durationMs: Long): String {
        val totalMinutes = (durationMs.coerceAtLeast(0L) / 60_000.0).roundToLong()
        return formatDurationMinutes(totalMinutes)
    }

    /** Formats sub-minute positive activity as "<1 m" instead of rounding down to "0 m". */
    fun formatUsageDurationMillis(durationMs: Long): String {
        val safe = durationMs.coerceAtLeast(0L)
        if (safe in 1L..59_999L) return "<1 m"
        return formatDurationMillis(safe)
    }

    /** Compact axis/badge duration (e.g. "6h", "4h 9m") without extra spaces. */
    fun formatDurationCompact(durationMs: Long): String {
        val mins = (durationMs.coerceAtLeast(0L) / 60_000.0).roundToLong().coerceAtLeast(0L)
        val hours = mins / 60
        val remMins = mins % 60
        return when {
            hours > 0 && remMins > 0 -> "${hours}h ${remMins}m"
            hours > 0 -> "${hours}h"
            else -> "${remMins}m"
        }
    }
}
