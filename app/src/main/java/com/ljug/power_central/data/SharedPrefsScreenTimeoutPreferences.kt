package com.ljug.power_central.data

import android.content.Context
import android.content.SharedPreferences
import com.ljug.power_central.domain.ScreenTimeoutPreferences

class SharedPrefsScreenTimeoutPreferences(
    context: Context
) : ScreenTimeoutPreferences {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getInitialSystemTimeout(): Int {
        return prefs.getInt(KEY_INITIAL_TIMEOUT, -1)
    }

    override fun setInitialSystemTimeout(timeoutMs: Int) {
        prefs.edit().putInt(KEY_INITIAL_TIMEOUT, timeoutMs).apply()
    }

    override fun hasInitialSystemTimeout(): Boolean {
        return prefs.contains(KEY_INITIAL_TIMEOUT) && prefs.getInt(KEY_INITIAL_TIMEOUT, -1) != -1
    }

    override fun clearInitialSystemTimeout() {
        prefs.edit().remove(KEY_INITIAL_TIMEOUT).apply()
    }

    override fun getBatteryTimeout(): Int {
        return prefs.getInt(KEY_BATTERY_TIMEOUT, DEFAULT_BATTERY_TIMEOUT)
    }

    override fun setBatteryTimeout(timeoutMs: Int) {
        prefs.edit().putInt(KEY_BATTERY_TIMEOUT, timeoutMs).apply()
    }

    override fun getPowerSaveTimeout(): Int {
        return prefs.getInt(KEY_POWER_SAVE_TIMEOUT, DEFAULT_POWER_SAVE_TIMEOUT)
    }

    override fun setPowerSaveTimeout(timeoutMs: Int) {
        prefs.edit().putInt(KEY_POWER_SAVE_TIMEOUT, timeoutMs).apply()
    }

    override fun getChargingTimeout(): Int {
        return prefs.getInt(KEY_CHARGING_TIMEOUT, DEFAULT_CHARGING_TIMEOUT)
    }

    override fun setChargingTimeout(timeoutMs: Int) {
        prefs.edit().putInt(KEY_CHARGING_TIMEOUT, timeoutMs).apply()
    }

    override fun isServiceEnabled(): Boolean {
        return prefs.getBoolean(KEY_SERVICE_ENABLED, false)
    }

    override fun setServiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SERVICE_ENABLED, enabled).apply()
    }

    override fun getLastAppliedProfile(): String? {
        return prefs.getString(KEY_LAST_APPLIED_PROFILE, null)
    }

    override fun setLastAppliedProfile(profile: String?) {
        prefs.edit().putString(KEY_LAST_APPLIED_PROFILE, profile).apply()
    }

    override fun getLastAppliedTimeout(): Int? {
        return if (prefs.contains(KEY_LAST_APPLIED_TIMEOUT)) prefs.getInt(KEY_LAST_APPLIED_TIMEOUT, 0) else null
    }

    override fun setLastAppliedTimeout(timeoutMs: Int?) {
        prefs.edit().apply {
            if (timeoutMs != null) putInt(KEY_LAST_APPLIED_TIMEOUT, timeoutMs) else remove(KEY_LAST_APPLIED_TIMEOUT)
        }.apply()
    }

    companion object {
        private const val PREFS_NAME = "screen_timeout_prefs"
        private const val KEY_INITIAL_TIMEOUT = "key_initial_system_timeout"
        private const val KEY_BATTERY_TIMEOUT = "key_battery_timeout_ms"
        private const val KEY_POWER_SAVE_TIMEOUT = "key_power_save_timeout_ms"
        private const val KEY_CHARGING_TIMEOUT = "key_charging_timeout_ms"
        private const val KEY_SERVICE_ENABLED = "key_service_enabled"
        private const val KEY_LAST_APPLIED_PROFILE = "key_last_applied_profile"
        private const val KEY_LAST_APPLIED_TIMEOUT = "key_last_applied_timeout_ms"

        const val DEFAULT_BATTERY_TIMEOUT = 60_000      // 1 minute
        const val DEFAULT_POWER_SAVE_TIMEOUT = 15_000   // 15 seconds
        const val DEFAULT_CHARGING_TIMEOUT = 600_000    // 10 minutes
    }
}
