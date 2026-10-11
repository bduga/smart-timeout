package com.ljug.power_central.domain

/**
 * Abstraction layer for interacting with Android System Settings and Power policies.
 * Enables 100% host JVM unit testability without unmockable platform statics.
 */
interface SystemSettingsAdapter {
    fun canWriteSettings(): Boolean
    fun getScreenOffTimeout(): Int
    fun setScreenOffTimeout(timeoutMs: Int): Boolean
    fun getStayOnWhilePluggedInFlags(): Int
    fun isPowerSaveMode(): Boolean
}
