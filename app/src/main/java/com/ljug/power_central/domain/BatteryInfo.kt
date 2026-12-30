package com.ljug.power_central.domain

import android.content.Context
import android.os.BatteryManager
import androidx.annotation.StringRes
import com.ljug.power_central.R

data class BatteryInfo(
    val isCharging: Boolean,
    val pluggedType: Int,
    /** Android says the battery is draining, which contradicts [isCharging] if it lasts. */
    val isDischarging: Boolean = false
) {
    @get:StringRes
    val descriptionResId: Int
        get() = when {
            !isCharging -> R.string.power_source_on_battery
            pluggedType == BatteryManager.BATTERY_PLUGGED_AC -> R.string.power_source_plugged_ac
            pluggedType == BatteryManager.BATTERY_PLUGGED_USB -> R.string.power_source_plugged_usb
            pluggedType == BatteryManager.BATTERY_PLUGGED_WIRELESS -> R.string.power_source_plugged_wireless
            else -> R.string.power_source_plugged_general
        }

    fun getDescription(context: Context): String {
        return context.getString(descriptionResId)
    }

    val pluggedSourceDescription: String
        get() = when {
            !isCharging -> "On Battery"
            pluggedType == BatteryManager.BATTERY_PLUGGED_AC -> "Plugged In (AC)"
            pluggedType == BatteryManager.BATTERY_PLUGGED_USB -> "Plugged In (USB)"
            pluggedType == BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Plugged In (Wireless)"
            else -> "Plugged In (Power Connected)"
        }
}
