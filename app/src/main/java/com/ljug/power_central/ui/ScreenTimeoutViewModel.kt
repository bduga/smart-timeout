package com.ljug.power_central.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ljug.power_central.data.AndroidSystemSettingsAdapter
import com.ljug.power_central.data.PowerStateHelper
import com.ljug.power_central.data.SharedPrefsScreenTimeoutPreferences
import com.ljug.power_central.domain.ScreenTimeoutManager
import com.ljug.power_central.service.ScreenTimeoutService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ScreenTimeoutUiState(
    val canWriteSettings: Boolean = false,
    val isServiceRunning: Boolean = false,
    val currentSystemTimeoutMs: Int = 60_000,
    val batteryTimeoutMs: Int = 60_000,
    val chargingTimeoutMs: Int = 600_000,
    val initialCachedTimeoutMs: Int = -1,
    val hasCachedInitialTimeout: Boolean = false,
    val isCharging: Boolean = false,
    val pluggedSourceDescription: String = "Unknown",
    val isStayAwakeConflict: Boolean = false,
    val isPowerSaveMode: Boolean = false,
    val userMessage: String? = null
)

class ScreenTimeoutViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val settingsAdapter = AndroidSystemSettingsAdapter(context)
    private val preferences = SharedPrefsScreenTimeoutPreferences(context)
    private val manager = ScreenTimeoutManager(settingsAdapter, preferences)

    private val _uiState = MutableStateFlow(ScreenTimeoutUiState())
    val uiState: StateFlow<ScreenTimeoutUiState> = _uiState.asStateFlow()

    init {
        refreshState()
    }

    fun refreshState() {
        val canWrite = settingsAdapter.canWriteSettings()
        val currentTimeout = settingsAdapter.getScreenOffTimeout()
        val batteryTimeout = preferences.getBatteryTimeout()
        val chargingTimeout = preferences.getChargingTimeout()
        val serviceRunning = preferences.isServiceEnabled()
        val hasCached = preferences.hasInitialSystemTimeout()
        val cachedInitial = preferences.getInitialSystemTimeout()

        val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context)
        val stayAwakeConflict = manager.checkStayAwakeConflict(batteryInfo.isCharging, batteryInfo.pluggedType)
        val powerSave = manager.isPowerSaveActive()

        _uiState.update {
            it.copy(
                canWriteSettings = canWrite,
                isServiceRunning = serviceRunning,
                currentSystemTimeoutMs = currentTimeout,
                batteryTimeoutMs = batteryTimeout,
                chargingTimeoutMs = chargingTimeout,
                initialCachedTimeoutMs = cachedInitial,
                hasCachedInitialTimeout = hasCached,
                isCharging = batteryInfo.isCharging,
                pluggedSourceDescription = batteryInfo.getDescription(context),
                isStayAwakeConflict = stayAwakeConflict,
                isPowerSaveMode = powerSave
            )
        }
    }

    fun setBatteryTimeout(timeoutMs: Int) {
        preferences.setBatteryTimeout(timeoutMs)
        _uiState.update { it.copy(batteryTimeoutMs = timeoutMs) }

        if (uiState.value.isServiceRunning && !uiState.value.isCharging) {
            val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context)
            manager.applyPowerProfile(batteryInfo.isCharging, batteryInfo.pluggedType)
            refreshState()
        }
    }

    fun setChargingTimeout(timeoutMs: Int) {
        preferences.setChargingTimeout(timeoutMs)
        _uiState.update { it.copy(chargingTimeoutMs = timeoutMs) }

        if (uiState.value.isServiceRunning && uiState.value.isCharging) {
            val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context)
            manager.applyPowerProfile(batteryInfo.isCharging, batteryInfo.pluggedType)
            refreshState()
        }
    }

    fun toggleService(enabled: Boolean) {
        if (enabled) {
            if (!settingsAdapter.canWriteSettings()) {
                _uiState.update {
                    it.copy(userMessage = context.getString(com.ljug.power_central.R.string.msg_write_permission_required))
                }
                return
            }
            preferences.setServiceEnabled(true)
            ScreenTimeoutService.start(context)
            val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context)
            manager.applyPowerProfile(batteryInfo.isCharging, batteryInfo.pluggedType)
        } else {
            preferences.setServiceEnabled(false)
            ScreenTimeoutService.stop(context)
            manager.standDownAndRestore()
        }
        refreshState()
    }

    fun revertToSystemDefaults() {
        val success = manager.revertToSystemDefaults()
        ScreenTimeoutService.stop(context)
        refreshState()
        _uiState.update {
            it.copy(
                userMessage = if (success) {
                    context.getString(com.ljug.power_central.R.string.msg_defaults_restored)
                } else {
                    context.getString(com.ljug.power_central.R.string.msg_defaults_restore_failed)
                }
            )
        }
    }

    fun dismissUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }
}
