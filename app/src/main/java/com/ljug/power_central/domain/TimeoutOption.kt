package com.ljug.power_central.domain

import android.content.Context
import androidx.annotation.StringRes
import com.ljug.power_central.BuildConfig
import com.ljug.power_central.R

data class TimeoutOption(
    val timeoutMs: Int,
    @StringRes val labelRes: Int,
    val defaultLabel: String = ""
) {
    fun getLabel(context: Context): String {
        return context.getString(labelRes)
    }

    companion object {
        val DEBUG_5_SECONDS = TimeoutOption(5_000, R.string.timeout_5_seconds, "5 seconds")

        fun getBatteryOptions(isDebug: Boolean = BuildConfig.DEBUG): List<TimeoutOption> {
            val base = listOf(
                TimeoutOption(15_000, R.string.timeout_15_seconds, "15 seconds"),
                TimeoutOption(30_000, R.string.timeout_30_seconds, "30 seconds"),
                TimeoutOption(60_000, R.string.timeout_1_minute, "1 minute"),
                TimeoutOption(120_000, R.string.timeout_2_minutes, "2 minutes"),
                TimeoutOption(300_000, R.string.timeout_5_minutes, "5 minutes"),
                TimeoutOption(600_000, R.string.timeout_10_minutes, "10 minutes"),
                TimeoutOption(900_000, R.string.timeout_15_minutes, "15 minutes"),
                TimeoutOption(1_800_000, R.string.timeout_30_minutes, "30 minutes"),
                TimeoutOption(3_600_000, R.string.timeout_1_hour, "1 hour")
            )
            return if (isDebug) listOf(DEBUG_5_SECONDS) + base else base
        }

        fun getChargingOptions(isDebug: Boolean = BuildConfig.DEBUG): List<TimeoutOption> {
            val base = listOf(
                TimeoutOption(60_000, R.string.timeout_1_minute, "1 minute"),
                TimeoutOption(120_000, R.string.timeout_2_minutes, "2 minutes"),
                TimeoutOption(300_000, R.string.timeout_5_minutes, "5 minutes"),
                TimeoutOption(600_000, R.string.timeout_10_minutes, "10 minutes"),
                TimeoutOption(900_000, R.string.timeout_15_minutes, "15 minutes"),
                TimeoutOption(1_800_000, R.string.timeout_30_minutes, "30 minutes"),
                TimeoutOption(3_600_000, R.string.timeout_1_hour, "1 hour"),
                TimeoutOption(86_400_000, R.string.timeout_24_hours_indefinite, "24 hours (Indefinite)")
            )
            return if (isDebug) listOf(DEBUG_5_SECONDS) + base else base
        }

        val BATTERY_OPTIONS: List<TimeoutOption>
            get() = getBatteryOptions()

        val CHARGING_OPTIONS: List<TimeoutOption>
            get() = getChargingOptions()

        fun formatDuration(timeoutMs: Int): String {
            return when {
                timeoutMs >= 86_400_000 -> "Indefinite (24h)"
                timeoutMs >= 3_600_000 -> "${timeoutMs / 3_600_000}h"
                timeoutMs >= 60_000 -> "${timeoutMs / 60_000}m"
                else -> "${timeoutMs / 1_000}s"
            }
        }

        fun formatDuration(context: Context, timeoutMs: Int): String {
            return when {
                timeoutMs >= 86_400_000 -> context.getString(R.string.duration_indefinite_24h)
                timeoutMs >= 3_600_000 -> context.getString(R.string.duration_hours_format, timeoutMs / 3_600_000)
                timeoutMs >= 60_000 -> context.getString(R.string.duration_minutes_format, timeoutMs / 60_000)
                else -> context.getString(R.string.duration_seconds_format, timeoutMs / 1_000)
            }
        }
    }
}
