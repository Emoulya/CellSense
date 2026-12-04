package com.cellsense.core.model

enum class AppLanguage(val tag: String) {
    ENGLISH("en"),
    INDONESIAN("id"),
}

enum class TemperatureUnit {
    CELSIUS,
    FAHRENHEIT,
}

enum class ThemePreference {
    SYSTEM,
    DARK,
    LIGHT,
}

enum class TimeRange(val label: String, val durationMs: Long) {
    ONE_MIN("1m", 60_000L),
    TEN_MIN("10m", 600_000L),
    ONE_HOUR("1h", 3_600_000L),
    SIX_HOURS("6h", 21_600_000L),
}

enum class HistoryRange(val days: Int) {
    SEVEN_DAYS(7),
    ONE_MONTH(30),
}

enum class HistoryMetric {
    LEVEL,
    POWER,
    TEMPERATURE,
}

enum class CurrentDirectionMode {
    CHARGING,
    DISCHARGING,
}

enum class UsageSortMode {
    BY_BATTERY,
    BY_TIME,
}
