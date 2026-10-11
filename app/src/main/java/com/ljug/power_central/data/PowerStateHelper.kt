package com.ljug.power_central.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.ljug.power_central.domain.BatteryInfo

object PowerStateHelper {

    fun getCurrentBatteryInfo(context: Context, triggeredIntent: Intent? = null): BatteryInfo {
        val stickyBatteryIntent: Intent? = try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            context.registerReceiver(null, filter)
        } catch (e: Exception) {
            null
        }

        val batteryIntent = if (triggeredIntent?.action == Intent.ACTION_BATTERY_CHANGED) {
            triggeredIntent
        } else {
            stickyBatteryIntent
        }

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        var chargePlug = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0

        // Device is considered plugged in if chargePlug is non-zero (AC, USB, Wireless, Dock),
        // or if Android reports status as CHARGING or FULL.
        var isCharging = (chargePlug != 0) ||
                (status == BatteryManager.BATTERY_STATUS_CHARGING) ||
                (status == BatteryManager.BATTERY_STATUS_FULL)

        // Explicit intent action overrides for immediate edge transitions
        if (triggeredIntent != null) {
            when (triggeredIntent.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    isCharging = true
                    if (chargePlug == 0) {
                        chargePlug = BatteryManager.BATTERY_PLUGGED_AC
                    }
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    isCharging = false
                    chargePlug = 0
                }
            }
        }

        return BatteryInfo(
            isCharging = isCharging,
            pluggedType = chargePlug
        )
    }
}
