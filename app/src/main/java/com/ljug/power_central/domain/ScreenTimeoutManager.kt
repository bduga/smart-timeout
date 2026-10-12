package com.ljug.power_central.domain

/**
 * Core business controller for dynamically managing the global screen timeout.
 * Implements the Cached State Loop, Revert-to-Defaults, and OS Conflict Fail-safes.
 */
class ScreenTimeoutManager(
    private val systemSettingsAdapter: SystemSettingsAdapter,
    private val preferences: ScreenTimeoutPreferences,
    private val actionLogRepository: ActionLogRepository? = null
) {

    /**
     * Applies the appropriate timeout profile based on current charging and power save states.
     * Caches the system's baseline timeout before making any first-time writes.
     */
    fun applyPowerProfile(
        isCharging: Boolean,
        pluggedType: Int = 0,
        isPowerSave: Boolean = isPowerSaveActive(),
        actionDesc: String? = null,
        reasonDesc: String? = null,
        baselineCaptureDesc: String? = null
    ): Boolean {
        if (!systemSettingsAdapter.canWriteSettings()) {
            return false
        }

        // Cached State Loop: capture baseline before first modification
        if (!preferences.hasInitialSystemTimeout()) {
            val currentSystemTimeout = systemSettingsAdapter.getScreenOffTimeout()
            preferences.setInitialSystemTimeout(currentSystemTimeout)
            val captureAction = baselineCaptureDesc ?: "Captured baseline timeout (${currentSystemTimeout / 1000}s)"
            actionLogRepository?.logAction(
                action = captureAction,
                reason = "Initial baseline capture"
            )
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
            val action = actionDesc ?: "Timeout set to ${targetTimeout / 1000}s"
            val reason = reasonDesc ?: when {
                isCharging -> "Power connected"
                isPowerSave -> "Power Saver enabled"
                else -> "On battery"
            }
            actionLogRepository?.logAction(action, reason)
        }
        return success
    }

    /**
     * Stands down the dynamic timeout management and restores the user's cached baseline timeout.
     */
    fun standDownAndRestore(
        actionDesc: String? = null,
        reasonDesc: String? = null
    ): Boolean {
        if (!systemSettingsAdapter.canWriteSettings()) {
            return false
        }
        if (preferences.hasInitialSystemTimeout()) {
            val initialTimeout = preferences.getInitialSystemTimeout()
            val success = systemSettingsAdapter.setScreenOffTimeout(initialTimeout)
            if (success) {
                val action = actionDesc ?: "Restored baseline timeout (${initialTimeout / 1000}s)"
                val reason = reasonDesc ?: "Dynamic management stood down"
                actionLogRepository?.logAction(action, reason)
            }
            return success
        }
        return false
    }

    /**
     * Explicit user mechanism to revert back to system defaults, clearing all caches
     * and disabling the dynamic service.
     */
    fun revertToSystemDefaults(
        actionDesc: String? = null,
        reasonDesc: String? = null
    ): Boolean {
        val restored = standDownAndRestore(actionDesc = actionDesc, reasonDesc = reasonDesc)
        preferences.clearInitialSystemTimeout()
        preferences.setServiceEnabled(false)
        preferences.setLastAppliedProfile(null)
        actionLogRepository?.logAction(
            action = actionDesc ?: "Reverted to system baseline defaults",
            reason = reasonDesc ?: "User requested revert"
        )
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
