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
import com.ljug.power_central.R
import com.ljug.power_central.data.AndroidSystemSettingsAdapter
import com.ljug.power_central.data.PowerStateHelper
import com.ljug.power_central.data.SharedPrefsScreenTimeoutPreferences
import com.ljug.power_central.domain.ScreenTimeoutManager
import com.ljug.power_central.service.ScreenTimeoutService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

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

    private var powerStateReceiver: BroadcastReceiver? = null
    private var settingsObserver: ContentObserver? = null

    init {
        registerReceivers()
        refreshState()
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
                isPowerSaveMode = powerSave
            )
        }
    }

    fun setBatteryTimeout(timeoutMs: Int) {
        preferences.setBatteryTimeout(timeoutMs)
        val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context)
        val isPowerSave = manager.isPowerSaveActive()
        if (preferences.isServiceEnabled() && !isPowerSave && !batteryInfo.isCharging) {
            manager.applyPowerProfile(batteryInfo.isCharging, batteryInfo.pluggedType, isPowerSave = false)
            ScreenTimeoutService.sync(context)
        }
        refreshState()
    }

    fun setPowerSaveTimeout(timeoutMs: Int) {
        preferences.setPowerSaveTimeout(timeoutMs)
        val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context)
        val isPowerSave = manager.isPowerSaveActive()
        if (preferences.isServiceEnabled() && isPowerSave && !batteryInfo.isCharging) {
            manager.applyPowerProfile(batteryInfo.isCharging, batteryInfo.pluggedType, isPowerSave = true)
            ScreenTimeoutService.sync(context)
        }
        refreshState()
    }

    fun setChargingTimeout(timeoutMs: Int) {
        preferences.setChargingTimeout(timeoutMs)
        val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context)
        val isPowerSave = manager.isPowerSaveActive()
        if (preferences.isServiceEnabled() && batteryInfo.isCharging) {
            manager.applyPowerProfile(batteryInfo.isCharging, batteryInfo.pluggedType, isPowerSave = isPowerSave)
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
            ScreenTimeoutService.start(context)
            val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(context)
            val isPowerSave = manager.isPowerSaveActive()
            manager.applyPowerProfile(batteryInfo.isCharging, batteryInfo.pluggedType, isPowerSave = isPowerSave)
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
                    context.getString(R.string.msg_defaults_restored)
                } else {
                    context.getString(R.string.msg_defaults_restore_failed)
                }
            )
        }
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
