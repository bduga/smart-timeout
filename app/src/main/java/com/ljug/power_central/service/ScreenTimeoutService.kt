package com.ljug.power_central.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.ljug.power_central.R
import com.ljug.power_central.data.AndroidSystemSettingsAdapter
import com.ljug.power_central.data.LocalizedActionLogText
import com.ljug.power_central.data.NotificationAccess
import com.ljug.power_central.data.PowerStateHelper
import com.ljug.power_central.data.SharedPrefsActionLogRepository
import com.ljug.power_central.data.SharedPrefsScreenTimeoutPreferences
import com.ljug.power_central.domain.BatteryInfo
import com.ljug.power_central.domain.PlugVerifier
import com.ljug.power_central.domain.ScreenTimeoutManager
import com.ljug.power_central.domain.TimeoutOption
import com.ljug.power_central.ui.MainActivity

class ScreenTimeoutService : Service() {

    private data class PowerSnapshot(val battery: BatteryInfo, val isPowerSave: Boolean)

    private lateinit var manager: ScreenTimeoutManager
    private lateinit var preferences: SharedPrefsScreenTimeoutPreferences
    private lateinit var settingsAdapter: AndroidSystemSettingsAdapter
    private lateinit var actionLogRepository: SharedPrefsActionLogRepository

    private var powerStateReceiver: BroadcastReceiver? = null
    private var lastSnapshot: PowerSnapshot? = null

    private val handler = Handler(Looper.getMainLooper())
    private val plugVerifier = PlugVerifier(SystemClock::uptimeMillis)
    private val confirmFalsePlug = Runnable { syncTimeoutToCurrentPowerState() }

    private val timeoutObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            if (!preferences.isServiceEnabled()) return
            manager.adoptExternalTimeout()
            showForegroundNotification()
        }
    }

    override fun onCreate() {
        super.onCreate()
        settingsAdapter = AndroidSystemSettingsAdapter(this)
        preferences = SharedPrefsScreenTimeoutPreferences(this)
        actionLogRepository = SharedPrefsActionLogRepository(this)
        manager = ScreenTimeoutManager(
            settingsAdapter, preferences, actionLogRepository, LocalizedActionLogText(this)
        )

        NotificationAccess(this).createChannel()
        registerPowerReceiver()
        contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_OFF_TIMEOUT), false, timeoutObserver
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            standDown()
            // Only stops the service if no newer start is waiting
            stopSelf(startId)
            return START_NOT_STICKY
        }

        // Android kills the app unless this follows startForegroundService() promptly, so do it first
        showForegroundNotification()

        // A null intent is the system restarting us, which must not turn a disabled service on
        if (intent != null && intent.action == null) {
            preferences.setServiceEnabled(true)
        }

        if (!preferences.isServiceEnabled()) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_REFRESH && isManaging) {
            recheckPowerState()
            return START_STICKY
        }

        val reason = if (intent?.action == ACTION_SYNC_STATE) {
            R.string.log_reason_user_selection
        } else {
            R.string.log_reason_service_start
        }
        syncTimeoutToCurrentPowerState(reason = getString(reason), force = true)
        return START_STICKY
    }

    private fun standDown() {
        isManaging = false
        if (preferences.isServiceEnabled()) {
            // Reached from the notification; the in-app switch disables and logs before stopping us
            preferences.setServiceEnabled(false)
            actionLogRepository.logAction(
                getString(R.string.log_action_service_disabled),
                getString(R.string.log_reason_notification)
            )
        }
        manager.standDownAndRestore()
    }

    private fun syncTimeoutToCurrentPowerState(
        triggeredIntent: Intent? = null,
        reason: String? = null,
        force: Boolean = false
    ) {
        if (!preferences.isServiceEnabled()) return

        val snapshot = takeSnapshot(triggeredIntent)
        // After a failed write, keep retrying even if the power state is unchanged
        if (!force && isManaging && snapshot == lastSnapshot) return

        val applied = manager.applyPowerProfile(
            isCharging = snapshot.battery.isCharging,
            isPowerSave = snapshot.isPowerSave,
            reasonDesc = reason ?: describeTransition(lastSnapshot, snapshot)
        )
        lastSnapshot = snapshot
        isManaging = showForegroundNotification(snapshot) && applied
    }

    private fun takeSnapshot(triggeredIntent: Intent? = null): PowerSnapshot {
        val battery = plugVerifier.verify(PowerStateHelper.getCurrentBatteryInfo(this, triggeredIntent))
        isFalselyPlugged = plugVerifier.isFalselyPlugged
        handler.removeCallbacks(confirmFalsePlug)
        if (plugVerifier.isWaiting) handler.postDelayed(confirmFalsePlug, PlugVerifier.CONFIRM_MS)
        return PowerSnapshot(battery, manager.isPowerSaveActive())
    }

    /**
     * Compares against Android's current battery state instead of waiting for an event, since plug
     * events can be delayed or missed while the device sleeps. Does nothing if we are up to date,
     * so a timeout the user chose in Settings is kept.
     */
    private fun recheckPowerState() {
        val previous = lastSnapshot ?: return
        val current = takeSnapshot()
        syncTimeoutToCurrentPowerState(
            reason = if (isFalselyPlugged) {
                describeTransition(previous, current)
            } else {
                getString(R.string.log_reason_noticed_late, describeTransition(previous, current))
            }
        )
    }

    private fun describeTransition(previous: PowerSnapshot?, current: PowerSnapshot): String = when {
        isFalselyPlugged -> getString(
            R.string.log_reason_false_plug,
            PowerStateHelper.getCurrentBatteryInfo(this).getDescription(this)
        )
        current.battery.isCharging ->
            getString(R.string.log_reason_power_connected, current.battery.getDescription(this))
        current.isPowerSave -> getString(R.string.log_reason_power_saver_enabled)
        previous != null && !previous.battery.isCharging && previous.isPowerSave ->
            getString(R.string.log_reason_power_saver_disabled)
        else -> getString(R.string.log_reason_power_disconnected)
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
                        Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> recheckPowerState()
                        in NotificationAccess.CHANGE_ACTIONS -> {
                            // Android does not bring the notification back by itself once unblocked
                            if (preferences.isServiceEnabled()) showForegroundNotification()
                        }
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                NotificationAccess.CHANGE_ACTIONS.forEach(::addAction)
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

    /**
     * Returns false if Android refused, which can happen when it restarts the service while the app
     * is in the background. The app then starts the service again the next time it is opened.
     */
    private fun showForegroundNotification(snapshot: PowerSnapshot? = lastSnapshot): Boolean {
        val notification = if (settingsAdapter.canWriteSettings()) {
            val battery = snapshot?.battery ?: takeSnapshot().battery
            val isPowerSave = snapshot?.isPowerSave ?: manager.isPowerSaveActive()
            val powerDesc = if (!battery.isCharging && isPowerSave) {
                getString(R.string.power_source_power_saver)
            } else {
                battery.getDescription(this)
            }
            val timeoutDesc = TimeoutOption.formatDuration(this, settingsAdapter.getScreenOffTimeout())
            buildNotification(
                title = getString(R.string.notification_title_format, timeoutDesc),
                content = getString(R.string.notification_content_format, powerDesc)
            )
        } else {
            buildNotification(
                title = getString(R.string.notification_paused_title),
                content = getString(R.string.notification_paused_content)
            )
        }
        return try {
            startForeground(NOTIFICATION_ID, notification)
            true
        } catch (e: IllegalStateException) { // ForegroundServiceStartNotAllowedException, Android 12+
            Log.w("ScreenTimeoutService", "Foreground start refused", e)
            false
        }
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

    override fun onDestroy() {
        isManaging = false
        isFalselyPlugged = false
        handler.removeCallbacks(confirmFalsePlug)
        contentResolver.unregisterContentObserver(timeoutObserver)
        // Nothing is managing the timeout from here on, so give the user's own value back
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
        const val ACTION_SYNC_STATE = "com.ljug.power_central.ACTION_SYNC_STATE"
        const val ACTION_REFRESH = "com.ljug.power_central.ACTION_REFRESH"

        /** True while the service is alive and its last timeout write succeeded. */
        @Volatile
        var isManaging = false
            private set

        /** True while Android reports power although the battery has been draining for a while. */
        @Volatile
        var isFalselyPlugged = false
            private set

        fun start(context: Context) {
            startForeground(context, Intent(context, ScreenTimeoutService::class.java))
        }

        private fun startForeground(context: Context, intent: Intent) {
            try {
                context.startForegroundService(intent)
            } catch (e: IllegalStateException) { // ForegroundServiceStartNotAllowedException, Android 12+
                // Still enabled, so opening the app starts it
                Log.w("ScreenTimeoutService", "Service start refused", e)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenTimeoutService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            context.startService(intent)
        }

        fun sync(context: Context) = sendIfEnabled(context, ACTION_SYNC_STATE)

        /** Rechecks the power state and shows the notification again if it was hidden. */
        fun refresh(context: Context) = sendIfEnabled(context, ACTION_REFRESH)

        private fun sendIfEnabled(context: Context, command: String) {
            val prefs = SharedPrefsScreenTimeoutPreferences(context)
            if (!prefs.isServiceEnabled()) return

            val intent = Intent(context, ScreenTimeoutService::class.java).apply {
                action = command
            }
            startForeground(context, intent)
        }
    }
}
