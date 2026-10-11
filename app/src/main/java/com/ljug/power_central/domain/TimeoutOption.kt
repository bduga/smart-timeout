package com.ljug.power_central.domain

import android.content.Context
import androidx.annotation.StringRes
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
        val BATTERY_OPTIONS = listOf(
            TimeoutOption(15_000, R.string.timeout_15_seconds, "15 seconds"),
            TimeoutOption(30_000, R.string.timeout_30_seconds, "30 seconds"),
            TimeoutOption(60_000, R.string.timeout_1_minute, "1 minute"),
            TimeoutOption(120_000, R.string.timeout_2_minutes, "2 minutes"),
            TimeoutOption(300_000, R.string.timeout_5_minutes, "5 minutes"),
            TimeoutOption(600_000, R.string.timeout_10_minutes, "10 minutes")
        )

        val CHARGING_OPTIONS = listOf(
            TimeoutOption(60_000, R.string.timeout_1_minute, "1 minute"),
            TimeoutOption(120_000, R.string.timeout_2_minutes, "2 minutes"),
            TimeoutOption(300_000, R.string.timeout_5_minutes, "5 minutes"),
            TimeoutOption(600_000, R.string.timeout_10_minutes, "10 minutes"),
            TimeoutOption(1_800_000, R.string.timeout_30_minutes, "30 minutes"),
            TimeoutOption(3_600_000, R.string.timeout_1_hour, "1 hour"),
            TimeoutOption(86_400_000, R.string.timeout_24_hours_indefinite, "24 hours (Indefinite)")
        )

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
