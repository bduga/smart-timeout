package com.ljug.power_central.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ljug.power_central.R
import com.ljug.power_central.data.AndroidSystemSettingsAdapter
import com.ljug.power_central.data.PowerStateHelper
import com.ljug.power_central.data.SharedPrefsActionLogRepository
import com.ljug.power_central.data.SharedPrefsScreenTimeoutPreferences
import com.ljug.power_central.domain.ActionLogEntry
import com.ljug.power_central.domain.ScreenTimeoutManager
import com.ljug.power_central.domain.TimeoutOption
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
    val powerSaveTimeoutMs: Int = 15_000,
    val chargingTimeoutMs: Int = 600_000,
    val initialCachedTimeoutMs: Int = -1,
    val hasCachedInitialTimeout: Boolean = false,
    val isCharging: Boolean = false,
    val pluggedSourceDescription: String = "Unknown",
    val isStayAwakeConflict: Boolean = false,
    val isPowerSaveMode: Boolean = false,
    val userMessage: String? = null,
    val actionLogs: List<ActionLogEntry> = emptyList()
)

class ScreenTimeoutViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val settingsAdapter = AndroidSystemSettingsAdapter(context)
    private val preferences = SharedPrefsScreenTimeoutPreferences(context)
    private val actionLogRepository = SharedPrefsActionLogRepository(context)
    private val manager = ScreenTimeoutManager(settingsAdapter, preferences, actionLogRepository)

    private val _uiState = MutableStateFlow(ScreenTimeoutUiState())
    val uiState: StateFlow<ScreenTimeoutUiState> = _uiState.asStateFlow()

    private var powerStateReceiver: BroadcastReceiver? = null
    private var settingsObserver: ContentObserver? = null

    init {
        registerReceivers()
        refreshState()
        viewModelScope.launch {
            actionLogRepository.observeLogs().collect { logs ->
                _uiState.update { it.copy(actionLogs = logs) }
            }
        }
    }

    private fun registerReceivers() {
        if (powerStateReceiver == null) {
            powerStateReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    refreshState(intent)
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            }
            try {
                ContextCompat.registerReceiver(
                    context,
                    powerStateReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
            } catch (e: Exception) {
                // Ignore if unable to register receiver
            }
        }

        if (settingsObserver == null) {
            settingsObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    refreshState()
                }
            }
            try {
                context.contentResolver.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.SCREEN_OFF_TIMEOUT),
                    false,
                    settingsObserver!!
                )
            } catch (e: Exception) {
                // Ignore if unable to register observer
            }
        }
    }

    fun refreshState(triggeredIntent: Intent? = null) {
        val canWrite = settingsAdapter.canWriteSettings()
        val currentTimeout = settingsAdapter.getScreenOffTimeout()
        val batteryTimeout = preferences.getBatteryTimeout()
        val powerSaveTimeout = preferences.getPowerSaveTimeout()
        val chargingTimeout = preferences.getChargingTimeout()
        val serviceRunning = preferences.isServiceEnabled()
        val hasCached = preferences.hasInitialSystemTimeout()
        val cachedInitial = preferences.getInitialSystemTimeout()
        val logs = actionLogRepository.getLogs()

        val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context, triggeredIntent)
        val stayAwakeConflict = manager.checkStayAwakeConflict(batteryInfo.isCharging, batteryInfo.pluggedType)
        val powerSave = manager.isPowerSaveActive()

        val powerDesc = when {
            batteryInfo.isCharging -> batteryInfo.getDescription(context)
            powerSave -> context.getString(R.string.power_source_power_saver)
            else -> batteryInfo.getDescription(context)
        }

        _uiState.update {
            it.copy(
                canWriteSettings = canWrite,
                isServiceRunning = serviceRunning,
                currentSystemTimeoutMs = currentTimeout,
                batteryTimeoutMs = batteryTimeout,
                powerSaveTimeoutMs = powerSaveTimeout,
                chargingTimeoutMs = chargingTimeout,
                initialCachedTimeoutMs = cachedInitial,
                hasCachedInitialTimeout = hasCached,
                isCharging = batteryInfo.isCharging,
                pluggedSourceDescription = powerDesc,
                isStayAwakeConflict = stayAwakeConflict,
                isPowerSaveMode = powerSave,
                actionLogs = logs
            )
        }
    }

    fun setBatteryTimeout(timeoutMs: Int) {
        preferences.setBatteryTimeout(timeoutMs)
        val formatted = TimeoutOption.formatDuration(context, timeoutMs)
        actionLogRepository.logAction(
            context.getString(R.string.log_action_battery_preset_changed, formatted),
            context.getString(R.string.log_reason_user_selection)
        )
        val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context)
        val isPowerSave = manager.isPowerSaveActive()
        if (preferences.isServiceEnabled() && !isPowerSave && !batteryInfo.isCharging) {
            val actionText = context.getString(R.string.log_action_timeout_set, formatted)
            val reasonText = context.getString(R.string.log_action_battery_preset_changed, formatted)
            manager.applyPowerProfile(
                batteryInfo.isCharging,
                batteryInfo.pluggedType,
                isPowerSave = false,
                actionDesc = actionText,
                reasonDesc = reasonText
            )
            ScreenTimeoutService.sync(context)
        }
        refreshState()
    }

    fun setPowerSaveTimeout(timeoutMs: Int) {
        preferences.setPowerSaveTimeout(timeoutMs)
        val formatted = TimeoutOption.formatDuration(context, timeoutMs)
        actionLogRepository.logAction(
            context.getString(R.string.log_action_power_saver_preset_changed, formatted),
            context.getString(R.string.log_reason_user_selection)
        )
        val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context)
        val isPowerSave = manager.isPowerSaveActive()
        if (preferences.isServiceEnabled() && isPowerSave && !batteryInfo.isCharging) {
            val actionText = context.getString(R.string.log_action_timeout_set, formatted)
            val reasonText = context.getString(R.string.log_action_power_saver_preset_changed, formatted)
            manager.applyPowerProfile(
                batteryInfo.isCharging,
                batteryInfo.pluggedType,
                isPowerSave = true,
                actionDesc = actionText,
                reasonDesc = reasonText
            )
            ScreenTimeoutService.sync(context)
        }
        refreshState()
    }

    fun setChargingTimeout(timeoutMs: Int) {
        preferences.setChargingTimeout(timeoutMs)
        val formatted = TimeoutOption.formatDuration(context, timeoutMs)
        actionLogRepository.logAction(
            context.getString(R.string.log_action_charging_preset_changed, formatted),
            context.getString(R.string.log_reason_user_selection)
        )
        val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context)
        val isPowerSave = manager.isPowerSaveActive()
        if (preferences.isServiceEnabled() && batteryInfo.isCharging) {
            val actionText = context.getString(R.string.log_action_timeout_set, formatted)
            val reasonText = context.getString(R.string.log_action_charging_preset_changed, formatted)
            manager.applyPowerProfile(
                batteryInfo.isCharging,
                batteryInfo.pluggedType,
                isPowerSave = isPowerSave,
                actionDesc = actionText,
                reasonDesc = reasonText
            )
            ScreenTimeoutService.sync(context)
        }
        refreshState()
    }

    fun toggleService(enabled: Boolean) {
        if (enabled) {
            if (!settingsAdapter.canWriteSettings()) {
                _uiState.update {
                    it.copy(userMessage = context.getString(R.string.msg_write_permission_required))
                }
                return
            }
            preferences.setServiceEnabled(true)
            actionLogRepository.logAction(
                context.getString(R.string.log_action_service_enabled),
                context.getString(R.string.log_reason_user_toggle)
            )
            ScreenTimeoutService.start(context)
            val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context)
            val isPowerSave = manager.isPowerSaveActive()
            val targetTimeoutMs = when {
                batteryInfo.isCharging -> preferences.getChargingTimeout()
                isPowerSave -> preferences.getPowerSaveTimeout()
                else -> preferences.getBatteryTimeout()
            }
            val formatted = TimeoutOption.formatDuration(context, targetTimeoutMs)
            val actionText = context.getString(R.string.log_action_timeout_set, formatted)
            val reasonText = when {
                batteryInfo.isCharging -> context.getString(R.string.log_reason_power_connected, batteryInfo.getDescription(context))
                isPowerSave -> context.getString(R.string.log_reason_power_saver_enabled)
                else -> context.getString(R.string.log_reason_power_disconnected)
            }
            val initialTimeout = if (!preferences.hasInitialSystemTimeout()) settingsAdapter.getScreenOffTimeout() else -1
            val baselineText = if (initialTimeout != -1) {
                context.getString(R.string.log_action_baseline_captured, TimeoutOption.formatDuration(context, initialTimeout))
            } else null

            manager.applyPowerProfile(
                batteryInfo.isCharging,
                batteryInfo.pluggedType,
                isPowerSave = isPowerSave,
                actionDesc = actionText,
                reasonDesc = reasonText,
                baselineCaptureDesc = baselineText
            )
        } else {
            preferences.setServiceEnabled(false)
            actionLogRepository.logAction(
                context.getString(R.string.log_action_service_disabled),
                context.getString(R.string.log_reason_user_toggle)
            )
            ScreenTimeoutService.stop(context)
            val initialTimeout = if (preferences.hasInitialSystemTimeout()) preferences.getInitialSystemTimeout() else -1
            val restoreAction = if (initialTimeout != -1) {
                context.getString(R.string.log_action_baseline_restored, TimeoutOption.formatDuration(context, initialTimeout))
            } else null

            manager.standDownAndRestore(
                actionDesc = restoreAction,
                reasonDesc = context.getString(R.string.log_reason_service_stand_down)
            )
        }
        refreshState()
    }

    fun revertToSystemDefaults() {
        val initialTimeout = if (preferences.hasInitialSystemTimeout()) preferences.getInitialSystemTimeout() else -1
        val restoreAction = if (initialTimeout != -1) {
            context.getString(R.string.log_action_baseline_restored, TimeoutOption.formatDuration(context, initialTimeout))
        } else null

        val success = manager.revertToSystemDefaults(
            actionDesc = restoreAction ?: context.getString(R.string.log_action_defaults_reverted),
            reasonDesc = context.getString(R.string.log_reason_user_toggle)
        )
        ScreenTimeoutService.stop(context)
        refreshState()
        _uiState.update {
            it.copy(
                userMessage = if (success) {
                    context.getString(R.string.msg_defaults_restored)
                } else {
                    context.getString(R.string.msg_defaults_restore_failed)
                }
            )
        }
    }

    fun clearLogs() {
        actionLogRepository.clearLogs()
    }

    fun dismissUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        powerStateReceiver?.let {
            try {
                context.unregisterReceiver(it)
            } catch (e: Exception) {
                // Ignore
            }
            powerStateReceiver = null
        }
        settingsObserver?.let {
            try {
                context.contentResolver.unregisterContentObserver(it)
            } catch (e: Exception) {
                // Ignore
            }
            settingsObserver = null
        }
    }
}
