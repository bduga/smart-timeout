package com.ljug.power_central.domain

/**
 * Core business controller for dynamically managing the global screen timeout.
 * Implements the Cached State Loop, Revert-to-Defaults, and OS Conflict Fail-safes.
 */
class ScreenTimeoutManager(
    private val systemSettingsAdapter: SystemSettingsAdapter,
    private val preferences: ScreenTimeoutPreferences
) {

    /**
     * Applies the appropriate timeout profile based on current charging and power save states.
     * Caches the system's baseline timeout before making any first-time writes.
     */
    fun applyPowerProfile(
        isCharging: Boolean,
        pluggedType: Int = 0,
        isPowerSave: Boolean = isPowerSaveActive()
    ): Boolean {
        if (!systemSettingsAdapter.canWriteSettings()) {
            return false
        }

        // Cached State Loop: capture baseline before first modification
        if (!preferences.hasInitialSystemTimeout()) {
            val currentSystemTimeout = systemSettingsAdapter.getScreenOffTimeout()
            preferences.setInitialSystemTimeout(currentSystemTimeout)
        }

        val targetTimeout = when {
            isCharging -> preferences.getChargingTimeout()
            isPowerSave -> preferences.getPowerSaveTimeout()
            else -> preferences.getBatteryTimeout()
        }

        val profileName = when {
            isCharging -> PROFILE_CHARGING
            isPowerSave -> PROFILE_POWER_SAVE
            else -> PROFILE_BATTERY
        }

        val success = systemSettingsAdapter.setScreenOffTimeout(targetTimeout)
        if (success) {
            preferences.setLastAppliedProfile(profileName)
        }
        return success
    }

    /**
     * Stands down the dynamic timeout management and restores the user's cached baseline timeout.
     */
    fun standDownAndRestore(): Boolean {
        if (!systemSettingsAdapter.canWriteSettings()) {
            return false
        }
        if (preferences.hasInitialSystemTimeout()) {
            val initialTimeout = preferences.getInitialSystemTimeout()
            return systemSettingsAdapter.setScreenOffTimeout(initialTimeout)
        }
        return false
    }

    /**
     * Explicit user mechanism to revert back to system defaults, clearing all caches
     * and disabling the dynamic service.
     */
    fun revertToSystemDefaults(): Boolean {
        val restored = standDownAndRestore()
        preferences.clearInitialSystemTimeout()
        preferences.setServiceEnabled(false)
        preferences.setLastAppliedProfile(null)
        return restored || !systemSettingsAdapter.canWriteSettings()
    }

    /**
     * Evaluates Settings.Global.STAY_ON_WHILE_PLUGGED_IN.
     * Returns true if the device is plugged in and the OS Stay-Awake developer policy
     * is set to override any screen timeout while charging.
     */
    fun checkStayAwakeConflict(isCharging: Boolean, pluggedType: Int): Boolean {
        if (!isCharging) return false
        val flags = systemSettingsAdapter.getStayOnWhilePluggedInFlags()
        if (flags == 0) return false
        return if (pluggedType != 0) {
            (flags and pluggedType) != 0
        } else {
            // General plugged in flag check
            flags != 0
        }
    }

    /**
     * Returns whether the OS Power Save mode (Battery Saver) is currently active.
     */
    fun isPowerSaveActive(): Boolean {
        return systemSettingsAdapter.isPowerSaveMode()
    }

    companion object {
        const val PROFILE_BATTERY = "BATTERY"
        const val PROFILE_CHARGING = "CHARGING"
        const val PROFILE_POWER_SAVE = "POWER_SAVE"
    }
}
