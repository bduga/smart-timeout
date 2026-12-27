package com.ljug.power_central.domain

/** The profile that applies to a power state, and the timeout chosen for it. */
data class ActiveProfile(val name: String, val timeoutMs: Int)

/**
 * Core business controller for dynamically managing the global screen timeout.
 *
 * The "baseline" is the timeout to restore when management is turned off. It is captured on
 * activation, follows any change made outside the app, and is cleared once restored.
 */
class ScreenTimeoutManager(
    private val systemSettingsAdapter: SystemSettingsAdapter,
    private val preferences: ScreenTimeoutPreferences,
    private val actionLogRepository: ActionLogRepository? = null,
    private val logText: ActionLogText = ActionLogText.Default
) {

    /** Decides which profile applies. Being plugged in takes priority over Power Saver. */
    fun selectProfile(
        isCharging: Boolean,
        isPowerSave: Boolean = isPowerSaveActive()
    ): ActiveProfile = when {
        isCharging -> ActiveProfile(PROFILE_CHARGING, preferences.getChargingTimeout())
        isPowerSave -> ActiveProfile(PROFILE_POWER_SAVE, preferences.getPowerSaveTimeout())
        else -> ActiveProfile(PROFILE_BATTERY, preferences.getBatteryTimeout())
    }

    /**
     * Applies the profile for the given power state, saving the baseline first.
     * Returns false if the system setting could not be written.
     */
    fun applyPowerProfile(
        isCharging: Boolean,
        isPowerSave: Boolean = isPowerSaveActive(),
        reasonDesc: String? = null
    ): Boolean {
        if (!systemSettingsAdapter.canWriteSettings()) return false

        val currentTimeout = systemSettingsAdapter.getScreenOffTimeout()
        if (preferences.hasInitialSystemTimeout()) {
            adoptExternalTimeout()
        } else {
            saveBaseline(currentTimeout, logText.initialCaptureReason)
        }

        val profile = selectProfile(isCharging, isPowerSave)
        if (!systemSettingsAdapter.setScreenOffTimeout(profile.timeoutMs)) return false

        val changed = currentTimeout != profile.timeoutMs ||
            preferences.getLastAppliedProfile() != profile.name
        preferences.setLastAppliedTimeout(profile.timeoutMs)
        preferences.setLastAppliedProfile(profile.name)
        if (changed) {
            val reason = reasonDesc ?: when (profile.name) {
                PROFILE_CHARGING -> "Power connected"
                PROFILE_POWER_SAVE -> "Power Saver enabled"
                else -> "On battery"
            }
            actionLogRepository?.logAction(logText.timeoutSet(profile.timeoutMs), reason)
        }
        return true
    }

    /**
     * If the system timeout is no longer what this app last wrote, someone else changed it:
     * remember that value as the one to restore. The active profile is not reapplied here, so
     * the user's choice stays in effect until the next power change.
     */
    fun adoptExternalTimeout() {
        if (!preferences.hasInitialSystemTimeout()) return
        val lastWritten = preferences.getLastAppliedTimeout() ?: return
        val current = systemSettingsAdapter.getScreenOffTimeout()
        if (current != lastWritten && current != preferences.getInitialSystemTimeout()) {
            saveBaseline(current, logText.externalChangeReason)
        }
    }

    /**
     * Restores the baseline and forgets it, so the next activation captures a fresh one.
     * If it cannot be restored now, it is kept for a later attempt.
     */
    fun standDownAndRestore(): Boolean {
        if (!systemSettingsAdapter.canWriteSettings()) return false
        if (!preferences.hasInitialSystemTimeout()) return false

        adoptExternalTimeout()
        val baseline = preferences.getInitialSystemTimeout()
        if (!systemSettingsAdapter.setScreenOffTimeout(baseline)) return false

        preferences.clearInitialSystemTimeout()
        preferences.setLastAppliedTimeout(null)
        preferences.setLastAppliedProfile(null)
        actionLogRepository?.logAction(logText.baselineRestored(baseline), logText.standDownReason)
        return true
    }

    private fun saveBaseline(timeoutMs: Int, reason: String) {
        preferences.setInitialSystemTimeout(timeoutMs)
        actionLogRepository?.logAction(logText.baselineCaptured(timeoutMs), reason)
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
            true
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
