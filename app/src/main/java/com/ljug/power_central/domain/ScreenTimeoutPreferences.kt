package com.ljug.power_central.domain

/**
 * Storage contract for user preferences and cached system timeout states.
 */
interface ScreenTimeoutPreferences {
    fun getInitialSystemTimeout(): Int
    fun setInitialSystemTimeout(timeoutMs: Int)
    fun hasInitialSystemTimeout(): Boolean
    fun clearInitialSystemTimeout()

    fun getBatteryTimeout(): Int
    fun setBatteryTimeout(timeoutMs: Int)

    fun getPowerSaveTimeout(): Int
    fun setPowerSaveTimeout(timeoutMs: Int)

    fun getChargingTimeout(): Int
    fun setChargingTimeout(timeoutMs: Int)

    fun isServiceEnabled(): Boolean
    fun setServiceEnabled(enabled: Boolean)

    fun getLastAppliedProfile(): String?
    fun setLastAppliedProfile(profile: String?)

    /** The timeout this app last wrote to the system, or null if it is not managing it. */
    fun getLastAppliedTimeout(): Int?
    fun setLastAppliedTimeout(timeoutMs: Int?)
}
