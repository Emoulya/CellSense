package com.cellsense.core.designsystem.icons

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.cellsense.core.designsystem.R

/**
 * Local vector icons for CellSense UI, replacing material-icons-extended to reduce
 * module dependency weight and build overhead while preserving Material icon geometry.
 */
object CellSenseIcons {

    object Filled {
        val BarChart: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_filled_bar_chart)

        val Battery5Bar: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_filled_battery5_bar)

        val BatteryChargingFull: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_filled_battery_charging_full)

        val Bolt: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_filled_bolt)

        val Settings: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_filled_settings)

        val VerifiedUser: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_filled_verified_user)

        val Warning: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_filled_warning)
    }

    object Outlined {
        val AcUnit: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_ac_unit)

        val Apps: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_apps)

        val BarChart: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_bar_chart)

        val Battery5Bar: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_battery5_bar)

        val BatteryChargingFull: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_battery_charging_full)

        val CalendarToday: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_calendar_today)

        val DarkMode: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_dark_mode)

        val DeleteOutline: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_delete_outline)

        val DeviceThermostat: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_device_thermostat)

        val Edit: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_edit)

        val ExpandLess: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_expand_less)

        val ExpandMore: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_expand_more)

        val Memory: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_memory)

        val MonitorHeart: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_monitor_heart)

        val NorthEast: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_north_east)

        val Schedule: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_schedule)

        val Settings: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_settings)

        val Tune: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_tune)

        val VerifiedUser: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_verified_user)

        val WarningAmber: ImageVector
            @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_outlined_warning_amber)
    }

    object AutoMirrored {
        object Filled {
            val ShowChart: ImageVector
                @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_am_filled_show_chart)
        }

        object Outlined {
            val ArrowBack: ImageVector
                @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_am_outlined_arrow_back)

            val KeyboardArrowRight: ImageVector
                @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_am_outlined_keyboard_arrow_right)

            val ShowChart: ImageVector
                @Composable get() = ImageVector.vectorResource(R.drawable.ic_cs_am_outlined_show_chart)
        }
    }
}
