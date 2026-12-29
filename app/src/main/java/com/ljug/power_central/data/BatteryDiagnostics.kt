package com.ljug.power_central.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.ljug.power_central.domain.ActionLogRepository

/**
 * TEST BUILD ONLY. Logs what Android claims about power next to live readings from the battery, to
 * find out whether the live ones reveal an unplug that Android itself has not noticed.
 */
class BatteryDiagnostics(private val context: Context, private val log: ActionLogRepository) {

    private val battery = context.getSystemService(BatteryManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private val periodic = object : Runnable {
        override fun run() {
            record("screen on, periodic")
            handler.postDelayed(this, INTERVAL_MS)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> { record("screen on"); startPeriodic() }
                Intent.ACTION_SCREEN_OFF -> { handler.removeCallbacks(periodic); record("screen off") }
                Intent.ACTION_POWER_CONNECTED -> record("plugged in")
                Intent.ACTION_POWER_DISCONNECTED -> record("unplugged")
            }
        }
    }

    fun start() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        record("service started")
        if (context.getSystemService(PowerManager::class.java).isInteractive) startPeriodic()
    }

    fun stop() {
        handler.removeCallbacks(periodic)
        try {
            context.unregisterReceiver(receiver)
        } catch (e: IllegalArgumentException) {
            // Never started
        }
    }

    private fun startPeriodic() {
        handler.removeCallbacks(periodic)
        // An early reading, once the current has settled after waking
        handler.postDelayed(periodic, FIRST_DELAY_MS)
    }

    private fun record(event: String) = log.logAction("Battery reading ($event)", reading())

    fun reading(): String {
        val claimed = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        fun extra(name: String) = claimed?.getIntExtra(name, -1) ?: -1
        return "Claimed: ${plug(extra(BatteryManager.EXTRA_PLUGGED))}, " +
            "${status(extra(BatteryManager.EXTRA_STATUS))}, ${extra(BatteryManager.EXTRA_LEVEL)}%, " +
            "${extra(BatteryManager.EXTRA_VOLTAGE)} mV, isCharging=${battery.isCharging}. " +
            "Live: ${status(battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS))}, " +
            "now ${milli(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)} mA, " +
            "avg ${milli(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)} mA, " +
            "charge ${milli(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)} mAh, " +
            "${number(battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))}%"
    }

    private fun milli(property: Int): String {
        val micro = battery.getIntProperty(property)
        return if (micro == Int.MIN_VALUE) "n/a" else (micro / 1000).toString()
    }

    private fun number(value: Int) = if (value == Int.MIN_VALUE) "n/a" else value.toString()

    private fun plug(type: Int) = when (type) {
        0 -> "unplugged"
        BatteryManager.BATTERY_PLUGGED_AC -> "AC"
        BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
        else -> "plug type $type"
    }

    private fun status(value: Int) = when (value) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "charging"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "discharging"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "not charging"
        BatteryManager.BATTERY_STATUS_FULL -> "full"
        else -> "status ${number(value)}"
    }

    private companion object {
        const val FIRST_DELAY_MS = 30_000L
        const val INTERVAL_MS = 5 * 60_000L
    }
}
