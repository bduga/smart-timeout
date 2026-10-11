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
import com.ljug.power_central.data.AndroidSystemSettingsAdapter
import com.ljug.power_central.data.PowerStateHelper
import com.ljug.power_central.data.SharedPrefsScreenTimeoutPreferences
import com.ljug.power_central.domain.ScreenTimeoutManager
import com.ljug.power_central.domain.TimeoutOption
import com.ljug.power_central.ui.MainActivity

class ScreenTimeoutService : Service() {

    private lateinit var manager: ScreenTimeoutManager
    private lateinit var preferences: SharedPrefsScreenTimeoutPreferences
    private lateinit var settingsAdapter: AndroidSystemSettingsAdapter

    private var powerStateReceiver: BroadcastReceiver? = null

    override fun onCreate() {
        super.onCreate()
        settingsAdapter = AndroidSystemSettingsAdapter(this)
        preferences = SharedPrefsScreenTimeoutPreferences(this)
        manager = ScreenTimeoutManager(settingsAdapter, preferences)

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

        preferences.setServiceEnabled(true)

        // Evaluate instantaneous power state and apply profile
        syncTimeoutToCurrentPowerState()

        return START_STICKY
    }

    private fun syncTimeoutToCurrentPowerState() {
        val batteryInfo = PowerStateHelper.getCurrentBatteryInfo(this)
        manager.applyPowerProfile(batteryInfo.isCharging, batteryInfo.pluggedType)
        updateForegroundNotification(batteryInfo.pluggedSourceDescription)
    }

    private fun registerPowerReceiver() {
        if (powerStateReceiver == null) {
            powerStateReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    when (intent?.action) {
                        Intent.ACTION_POWER_CONNECTED,
                        Intent.ACTION_POWER_DISCONNECTED,
                        PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                            syncTimeoutToCurrentPowerState()
                        }
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            }
            registerReceiver(powerStateReceiver, filter)
        }
    }

    private fun updateForegroundNotification(powerDesc: String) {
        val currentTimeoutMs = settingsAdapter.getScreenOffTimeout()
        val timeoutDesc = TimeoutOption.formatDuration(this, currentTimeoutMs)

        val notification = buildNotification(
            title = getString(com.ljug.power_central.R.string.notification_title_format, timeoutDesc),
            content = getString(com.ljug.power_central.R.string.notification_content_format, powerDesc)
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
                getString(com.ljug.power_central.R.string.action_stand_down),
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
                getString(com.ljug.power_central.R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(com.ljug.power_central.R.string.notification_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        // Cached State Loop: Stand down and restore user baseline timeout
        manager.standDownAndRestore()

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
    }
}
