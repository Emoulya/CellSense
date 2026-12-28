package com.cellsense.core.common.navigation

enum class WidgetDeepLinkTarget(val wireKey: String) {
    HOME("home"),
    HISTORY("history"),
    USAGE("usage"),
    SETTINGS("settings"),
    VOLTAGE("voltage"),
    CURRENT_CHARGING("current_charging"),
    CURRENT_DISCHARGING("current_discharging"),
    WATTAGE("wattage"),
    TEMPERATURE("temperature"),
    DISCHARGE("discharge"),
    HEALTH("health"),
    ;

    companion object {
        const val ACTION_OPEN_WIDGET_ROUTE = "com.cellsense.app.action.OPEN_WIDGET_ROUTE"
        const val EXTRA_WIDGET_ROUTE = "com.cellsense.app.extra.WIDGET_ROUTE"

        fun fromWireKey(raw: String?): WidgetDeepLinkTarget? {
            if (raw.isNullOrBlank()) return null
            return entries.firstOrNull { it.wireKey == raw }
        }
    }
}
