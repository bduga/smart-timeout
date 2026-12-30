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
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ljug.power_central.R
import com.ljug.power_central.data.AndroidSystemSettingsAdapter
import com.ljug.power_central.data.NotificationAccess
import com.ljug.power_central.data.PowerStateHelper
import com.ljug.power_central.data.SharedPrefsActionLogRepository
import com.ljug.power_central.data.SharedPrefsScreenTimeoutPreferences
import com.ljug.power_central.domain.ActionLogEntry
import com.ljug.power_central.domain.BatteryInfo
import com.ljug.power_central.domain.PlugVerifier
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
    val isNotificationVisible: Boolean = false,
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
    private val manager = ScreenTimeoutManager(settingsAdapter, preferences)

    private val notificationAccess = NotificationAccess(context).apply { createChannel() }
    private var wasNotificationVisible = notificationAccess.isVisible()

    private val _uiState = MutableStateFlow(ScreenTimeoutUiState())
    val uiState: StateFlow<ScreenTimeoutUiState> = _uiState.asStateFlow()

    private var powerStateReceiver: BroadcastReceiver? = null
    private var settingsObserver: ContentObserver? = null

    init {
        registerReceivers()
        refreshState()
        viewModelScope.launch {
            // The service logs everything it does, so a new entry also means its state may have changed
            actionLogRepository.observeLogs().collect { refreshState() }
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
                NotificationAccess.CHANGE_ACTIONS.forEach(::addAction)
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

    /** The service may have found that the power connection Android reports is not real. */
    private fun currentBattery(triggeredIntent: Intent? = null): BatteryInfo =
        if (ScreenTimeoutService.isFalselyPlugged) {
            PlugVerifier.ON_BATTERY
        } else {
            PowerStateHelper.getCurrentBatteryInfo(context, triggeredIntent)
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

        val batteryInfo = currentBattery(triggeredIntent)
        val stayAwakeConflict = manager.checkStayAwakeConflict(batteryInfo.isCharging, batteryInfo.pluggedType)
        val powerSave = manager.isPowerSaveActive()

        val notificationVisible = notificationAccess.isVisible()
        if (notificationVisible && !wasNotificationVisible) {
            // Android does not bring the notification back by itself once allowed
            ScreenTimeoutService.refresh(context)
        }
        wasNotificationVisible = notificationVisible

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
                isNotificationVisible = notificationVisible,
                actionLogs = logs
            )
        }
    }

    /**
     * Restarts a service that should be running but was killed, or that is waiting for permission.
     * A running one is asked to recheck the power state in case it missed an event.
     */
    fun ensureServiceRunning() {
        if (!preferences.isServiceEnabled() || !settingsAdapter.canWriteSettings()) return
        if (ScreenTimeoutService.isManaging) {
            ScreenTimeoutService.refresh(context)
        } else {
            ScreenTimeoutService.start(context)
        }
    }

    fun setBatteryTimeout(timeoutMs: Int) {
        preferences.setBatteryTimeout(timeoutMs)
        onPresetChanged(
            ScreenTimeoutManager.PROFILE_BATTERY, R.string.log_action_battery_preset_changed, timeoutMs
        )
    }

    fun setPowerSaveTimeout(timeoutMs: Int) {
        preferences.setPowerSaveTimeout(timeoutMs)
        onPresetChanged(
            ScreenTimeoutManager.PROFILE_POWER_SAVE, R.string.log_action_power_saver_preset_changed, timeoutMs
        )
    }

    fun setChargingTimeout(timeoutMs: Int) {
        preferences.setChargingTimeout(timeoutMs)
        onPresetChanged(
            ScreenTimeoutManager.PROFILE_CHARGING, R.string.log_action_charging_preset_changed, timeoutMs
        )
    }

    private fun onPresetChanged(profile: String, @StringRes logAction: Int, timeoutMs: Int) {
        actionLogRepository.logAction(
            context.getString(logAction, TimeoutOption.formatDuration(context, timeoutMs)),
            context.getString(R.string.log_reason_user_selection)
        )
        val isCharging = currentBattery().isCharging
        if (manager.selectProfile(isCharging).name == profile) {
            ScreenTimeoutService.sync(context)
        }
        refreshState()
    }

    /** Records the user's choice; the service does the actual applying and restoring. */
    fun toggleService(enabled: Boolean) {
        if (enabled && !settingsAdapter.canWriteSettings()) {
            _uiState.update {
                it.copy(userMessage = context.getString(R.string.msg_write_permission_required))
            }
            return
        }
        preferences.setServiceEnabled(enabled)
        actionLogRepository.logAction(
            context.getString(
                if (enabled) R.string.log_action_service_enabled else R.string.log_action_service_disabled
            ),
            context.getString(R.string.log_reason_user_toggle)
        )
        if (enabled) ScreenTimeoutService.start(context) else ScreenTimeoutService.stop(context)
        refreshState()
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
