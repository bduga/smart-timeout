package com.ljug.power_central.domain

class FakeSystemSettingsAdapter(
    var initialTimeout: Int = 30_000,
    var canWrite: Boolean = true,
    var stayOnFlags: Int = 0,
    var isPowerSave: Boolean = false
) : SystemSettingsAdapter {

    private var currentTimeout: Int = initialTimeout

    override fun canWriteSettings(): Boolean = canWrite

    override fun getScreenOffTimeout(): Int = currentTimeout

    override fun setScreenOffTimeout(timeoutMs: Int): Boolean {
        if (!canWrite) return false
        currentTimeout = timeoutMs
        return true
    }

    override fun getStayOnWhilePluggedInFlags(): Int = stayOnFlags

    override fun isPowerSaveMode(): Boolean = isPowerSave
}

class FakeTimeoutPreferences(
    private var batteryTimeoutVal: Int = 60_000,
    private var powerSaveTimeoutVal: Int = 15_000,
    private var chargingTimeoutVal: Int = 600_000,
    private var serviceEnabledVal: Boolean = false,
    private var initialSystemTimeoutVal: Int = -1,
    private var lastAppliedProfileVal: String? = null
) : ScreenTimeoutPreferences {

    override fun getInitialSystemTimeout(): Int = initialSystemTimeoutVal

    override fun setInitialSystemTimeout(timeoutMs: Int) {
        initialSystemTimeoutVal = timeoutMs
    }

    override fun hasInitialSystemTimeout(): Boolean = initialSystemTimeoutVal != -1

    override fun clearInitialSystemTimeout() {
        initialSystemTimeoutVal = -1
    }

    override fun getBatteryTimeout(): Int = batteryTimeoutVal

    override fun setBatteryTimeout(timeoutMs: Int) {
        batteryTimeoutVal = timeoutMs
    }

    override fun getPowerSaveTimeout(): Int = powerSaveTimeoutVal

    override fun setPowerSaveTimeout(timeoutMs: Int) {
        powerSaveTimeoutVal = timeoutMs
    }

    override fun getChargingTimeout(): Int = chargingTimeoutVal

    override fun setChargingTimeout(timeoutMs: Int) {
        chargingTimeoutVal = timeoutMs
    }

    override fun isServiceEnabled(): Boolean = serviceEnabledVal

    override fun setServiceEnabled(enabled: Boolean) {
        serviceEnabledVal = enabled
    }

    override fun getLastAppliedProfile(): String? = lastAppliedProfileVal

    override fun setLastAppliedProfile(profile: String?) {
        lastAppliedProfileVal = profile
    }

    private var lastAppliedTimeoutVal: Int? = null

    override fun getLastAppliedTimeout(): Int? = lastAppliedTimeoutVal

    override fun setLastAppliedTimeout(timeoutMs: Int?) {
        lastAppliedTimeoutVal = timeoutMs
    }
}

class FakeActionLogRepository : ActionLogRepository {
    val recordedLogs = mutableListOf<ActionLogEntry>()
    private val _logsFlow = kotlinx.coroutines.flow.MutableStateFlow<List<ActionLogEntry>>(emptyList())

    override fun logAction(action: String, reason: String) {
        val entry = ActionLogEntry(
            id = java.util.UUID.randomUUID().toString(),
            timestamp = System.currentTimeMillis(),
            action = action,
            reason = reason
        )
        recordedLogs.add(0, entry)
        _logsFlow.value = recordedLogs.toList()
    }

    override fun getLogs(): List<ActionLogEntry> = recordedLogs.toList()

    override fun observeLogs(): kotlinx.coroutines.flow.Flow<List<ActionLogEntry>> = _logsFlow

    override fun clearLogs() {
        recordedLogs.clear()
        _logsFlow.value = emptyList()
    }
}
