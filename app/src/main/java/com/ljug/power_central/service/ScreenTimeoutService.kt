package com.ljug.power_central.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.ljug.power_central.R
import com.ljug.power_central.data.AndroidSystemSettingsAdapter
import com.ljug.power_central.data.PowerStateHelper
import com.ljug.power_central.data.SharedPrefsActionLogRepository
import com.ljug.power_central.data.SharedPrefsScreenTimeoutPreferences
import com.ljug.power_central.domain.ScreenTimeoutManager
import com.ljug.power_central.domain.TimeoutOption
import com.ljug.power_central.ui.MainActivity

class ScreenTimeoutService : Service() {

    private lateinit var manager: ScreenTimeoutManager
    private lateinit var preferences: SharedPrefsScreenTimeoutPreferences
    private lateinit var settingsAdapter: AndroidSystemSettingsAdapter

    private var powerStateReceiver: BroadcastReceiver? = null
    private var lastChargingState: Boolean? = null
    private var lastPluggedType: Int? = null
    private var lastPowerSaveState: Boolean? = null

    override fun onCreate() {
        super.onCreate()
        settingsAdapter = AndroidSystemSettingsAdapter(this)
        preferences = SharedPrefsScreenTimeoutPreferences(this)
        val actionLogRepository = SharedPrefsActionLogRepository(this)
        manager = ScreenTimeoutManager(settingsAdapter, preferences, actionLogRepository)

        createNotificationChannel()
        registerPowerReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            preferences.setServiceEnabled(false)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!settingsAdapter.canWriteSettings()) {
            preferences.setServiceEnabled(false)
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_SYNC_STATE) {
            if (preferences.isServiceEnabled()) {
                syncTimeoutToCurrentPowerState(force = true)
            }
            return START_STICKY
        }

        preferences.setServiceEnabled(true)

        // Evaluate instantaneous power state and apply profile
        syncTimeoutToCurrentPowerState(force = true)

        return START_STICKY
    }

    private fun syncTimeoutToCurrentPowerState(triggeredIntent: Intent? = null, force: Boolean = false) {
        val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(this, triggeredIntent)
        val isPowerSave = manager.isPowerSaveActive()

        if (!force &&
            batteryInfo.isCharging == lastChargingState &&
            batteryInfo.pluggedType == lastPluggedType &&
            isPowerSave == lastPowerSaveState
        ) {
            return
        }
        lastChargingState = batteryInfo.isCharging
        lastPluggedType = batteryInfo.pluggedType
        lastPowerSaveState = isPowerSave

        val targetTimeoutMs = when {
            batteryInfo.isCharging -> preferences.getChargingTimeout()
            isPowerSave -> preferences.getPowerSaveTimeout()
            else -> preferences.getBatteryTimeout()
        }
        val formattedTimeout = TimeoutOption.formatDuration(this, targetTimeoutMs)
        val actionText = getString(R.string.log_action_timeout_set, formattedTimeout)

        val reasonText = when {
            batteryInfo.isCharging -> getString(R.string.log_reason_power_connected, batteryInfo.getDescription(this))
            isPowerSave -> getString(R.string.log_reason_power_saver_enabled)
            else -> getString(R.string.log_reason_power_disconnected)
        }

        val initialTimeout = if (!preferences.hasInitialSystemTimeout()) settingsAdapter.getScreenOffTimeout() else -1
        val baselineText = if (initialTimeout != -1) {
            getString(R.string.log_action_baseline_captured, TimeoutOption.formatDuration(this, initialTimeout))
        } else null

        manager.applyPowerProfile(
            isCharging = batteryInfo.isCharging,
            pluggedType = batteryInfo.pluggedType,
            isPowerSave = isPowerSave,
            actionDesc = actionText,
            reasonDesc = reasonText,
            baselineCaptureDesc = baselineText
        )

        val desc = when {
            batteryInfo.isCharging -> batteryInfo.getDescription(this)
            isPowerSave -> getString(R.string.power_source_power_saver)
            else -> batteryInfo.getDescription(this)
        }
        updateForegroundNotification(desc)
    }

    private fun registerPowerReceiver() {
        if (powerStateReceiver == null) {
            powerStateReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    when (intent?.action) {
                        Intent.ACTION_POWER_CONNECTED,
                        Intent.ACTION_POWER_DISCONNECTED,
                        Intent.ACTION_BATTERY_CHANGED,
                        PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                            syncTimeoutToCurrentPowerState(intent)
                        }
                    }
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
                    this,
                    powerStateReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
            } catch (e: Exception) {
                // Ignore if unable to register
            }
        }
    }

    private fun updateForegroundNotification(powerDesc: String) {
        val currentTimeoutMs = settingsAdapter.getScreenOffTimeout()
        val timeoutDesc = TimeoutOption.formatDuration(this, currentTimeoutMs)

        val notification = buildNotification(
            title = getString(R.string.notification_title_format, timeoutDesc),
            content = getString(R.string.notification_content_format, powerDesc)
        )
        startForeground(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(title: String, content: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ScreenTimeoutService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setContentIntent(openAppPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.action_stand_down),
                stopPendingIntent
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        // Cached State Loop: Stand down and restore user baseline timeout
        val initialTimeout = if (preferences.hasInitialSystemTimeout()) preferences.getInitialSystemTimeout() else -1
        val restoreAction = if (initialTimeout != -1) {
            getString(R.string.log_action_baseline_restored, TimeoutOption.formatDuration(this, initialTimeout))
        } else null

        manager.standDownAndRestore(
            actionDesc = restoreAction,
            reasonDesc = getString(R.string.log_reason_service_stand_down)
        )

        powerStateReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (e: Exception) {
                // Ignore if not registered
            }
            powerStateReceiver = null
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "screen_timeout_monitor_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP_SERVICE = "com.ljug.power_central.ACTION_STOP_SERVICE"
        const val ACTION_SYNC_STATE = "com.ljug.power_central.ACTION_SYNC_STATE"

        fun start(context: Context) {
            val intent = Intent(context, ScreenTimeoutService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenTimeoutService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            context.startService(intent)
        }

        fun sync(context: Context) {
            val prefs = SharedPrefsScreenTimeoutPreferences(context)
            if (!prefs.isServiceEnabled()) return

            val intent = Intent(context, ScreenTimeoutService::class.java).apply {
                action = ACTION_SYNC_STATE
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                // Ignore
            }
        }
    }
}
