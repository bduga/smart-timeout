package com.ljug.power_central.service

import android.app.Application
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.Service
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ljug.power_central.data.SharedPrefsActionLogRepository
import com.ljug.power_central.data.SharedPrefsScreenTimeoutPreferences
import com.ljug.power_central.setCanWriteSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowContextWrapper
import java.time.Duration

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ScreenTimeoutServiceTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val preferences = SharedPrefsScreenTimeoutPreferences(app)
    private val log = SharedPrefsActionLogRepository(app)
    private lateinit var controller: ServiceController<ScreenTimeoutService>

    @Before
    fun setUp() {
        setCanWriteSettings(app, true)
        preferences.setServiceEnabled(false)
        setSystemTimeout(30_000)
        controller = Robolectric.buildService(ScreenTimeoutService::class.java).create()
    }

    @After
    fun tearDown() {
        controller.destroy()
    }

    @Test
    fun start_appliesBatteryProfile() {
        send(null)

        assertEquals(60_000, systemTimeout())
        assertTrue(preferences.isServiceEnabled())
    }

    @Test
    fun startWithoutPermission_entersForegroundAndAsksForPermission() {
        setCanWriteSettings(app, false)

        send(null)

        assertEquals("Screen Timeout paused", notificationTitle())
        assertTrue(preferences.isServiceEnabled())
    }

    @Test
    fun syncWhileDisabled_entersForegroundThenStops() {
        send(ScreenTimeoutService.ACTION_SYNC_STATE)

        assertEquals(
            ScreenTimeoutService.NOTIFICATION_ID,
            shadowOf(controller.get()).lastForegroundNotificationId
        )
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
        assertEquals(30_000, systemTimeout())
    }

    @Test
    fun stop_restoresBaselineAndOnlyStopsItsOwnStartId() {
        send(null, startId = 1)

        send(ScreenTimeoutService.ACTION_STOP_SERVICE, startId = 2)

        assertEquals(30_000, systemTimeout())
        assertFalse(preferences.isServiceEnabled())
        assertEquals(2, shadowOf(controller.get()).stopSelfId)
    }

    @Test
    fun broadcastAfterStop_doesNotReapplyProfile() {
        send(null)
        send(ScreenTimeoutService.ACTION_STOP_SERVICE, startId = 2)

        broadcast(Intent.ACTION_POWER_CONNECTED)

        assertEquals(30_000, systemTimeout())
    }

    @Test
    fun powerSaverTurnedOff_logsPowerSaverReason() {
        val powerManager = shadowOf(app.getSystemService(PowerManager::class.java))
        powerManager.setIsPowerSaveMode(true)
        send(null)

        powerManager.setIsPowerSaveMode(false)
        broadcast(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)

        assertEquals("Power Saver mode deactivated", log.getLogs().first().reason)
    }

    @Test
    fun externalChange_becomesBaselineUntilNextPowerChange() {
        send(null)

        setSystemTimeout(300_000)
        app.contentResolver.notifyChange(
            Settings.System.getUriFor(Settings.System.SCREEN_OFF_TIMEOUT), null
        )
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(300_000, preferences.getInitialSystemTimeout())
        assertEquals(300_000, systemTimeout())
        assertEquals("Screen Timeout: 5m", notificationTitle())

        broadcast(Intent.ACTION_POWER_CONNECTED)
        assertEquals(600_000, systemTimeout())
    }

    @Test
    fun permissionRevokedDuringPowerChange_isRetriedOnceGranted() {
        send(null)
        setCanWriteSettings(app, false)
        broadcast(Intent.ACTION_POWER_CONNECTED)
        assertEquals("Screen Timeout paused", notificationTitle())

        setCanWriteSettings(app, true)
        broadcast(Intent.ACTION_POWER_CONNECTED)

        assertEquals(600_000, systemTimeout())
        assertEquals("Screen Timeout: 10m", notificationTitle())
    }

    @Test
    fun systemRestart_doesNotReenableDisabledService() {
        controller.get().onStartCommand(null, 0, 1)

        assertFalse(preferences.isServiceEnabled())
        assertEquals(30_000, systemTimeout())
    }

    @Test
    fun stopFromNotification_logsThatManagementWasDisabled() {
        send(null)
        send(ScreenTimeoutService.ACTION_STOP_SERVICE, startId = 2)

        assertTrue(log.getLogs().any {
            it.action == "Dynamic management disabled" && it.reason == "Stand Down from notification"
        })
    }

    @Test
    fun refreshNotification_keepsExternallyChosenTimeout() {
        send(null)
        setSystemTimeout(300_000)

        send("com.ljug.power_central.ACTION_REFRESH", startId = 2)

        assertEquals(300_000, systemTimeout())
        assertEquals("Screen Timeout: 5m", notificationTitle())
    }

    @Test
    fun wakingUp_correctsPowerStateMissedWhileAsleep() {
        send(null)
        missUnplugEvent()

        broadcast(Intent.ACTION_SCREEN_ON)

        assertEquals(60_000, systemTimeout())
        assertEquals(
            "Power disconnected (Running on battery), noticed on wake or app open",
            log.getLogs().first().reason
        )
    }

    @Test
    fun openingApp_correctsMissedPowerState() {
        send(null)
        missUnplugEvent()

        send(ScreenTimeoutService.ACTION_REFRESH, startId = 2)

        assertEquals(60_000, systemTimeout())
    }

    @Test
    fun wakingUp_keepsExternallyChosenTimeoutWhenPowerIsUnchanged() {
        send(null)
        setSystemTimeout(300_000)

        broadcast(Intent.ACTION_SCREEN_ON)

        assertEquals(300_000, systemTimeout())
    }

    @Test
    fun pluggedInButDraining_switchesToBatteryAfterAWhile() {
        stickyBattery(BatteryManager.BATTERY_PLUGGED_USB, BatteryManager.BATTERY_STATUS_FULL)
        send(null)
        assertEquals(600_000, systemTimeout())

        stickyBattery(BatteryManager.BATTERY_PLUGGED_USB, BatteryManager.BATTERY_STATUS_DISCHARGING)
        assertEquals(600_000, systemTimeout())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31))

        assertEquals(60_000, systemTimeout())
        assertTrue(ScreenTimeoutService.isFalselyPlugged)
        assertTrue(log.getLogs().any {
            it.reason == "Battery is draining, although Android reports: Plugged In (USB)"
        })
    }

    @Test
    fun genuinePlugIn_isNotMistakenForFalseOne() {
        stickyBattery(0, BatteryManager.BATTERY_STATUS_DISCHARGING)
        send(null)

        broadcast(Intent.ACTION_POWER_CONNECTED)
        stickyBattery(BatteryManager.BATTERY_PLUGGED_USB, BatteryManager.BATTERY_STATUS_DISCHARGING)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        stickyBattery(BatteryManager.BATTERY_PLUGGED_USB, BatteryManager.BATTERY_STATUS_CHARGING)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2))

        assertEquals(600_000, systemTimeout())
        assertFalse(ScreenTimeoutService.isFalselyPlugged)
    }

    @Test
    fun realUnplugAfterFalsePlug_keepsExternallyChosenTimeout() {
        stickyBattery(BatteryManager.BATTERY_PLUGGED_USB, BatteryManager.BATTERY_STATUS_DISCHARGING)
        send(null)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31))
        setSystemTimeout(300_000)

        broadcast(Intent.ACTION_POWER_DISCONNECTED)

        assertEquals(300_000, systemTimeout())
    }

    @Suppress("DEPRECATION")
    private fun stickyBattery(plugged: Int, status: Int) {
        app.sendStickyBroadcast(batteryIntent(plugged).putExtra(BatteryManager.EXTRA_STATUS, status))
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** Leaves the service believing it is on USB while Android's current battery state says unplugged. */
    @Suppress("DEPRECATION")
    private fun missUnplugEvent() {
        app.sendStickyBroadcast(batteryIntent(plugged = 0))
        shadowOf(Looper.getMainLooper()).idle()
        app.sendBroadcast(batteryIntent(plugged = BatteryManager.BATTERY_PLUGGED_USB))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(600_000, systemTimeout())
    }

    private fun batteryIntent(plugged: Int) = Intent(Intent.ACTION_BATTERY_CHANGED)
        .putExtra(BatteryManager.EXTRA_PLUGGED, plugged)
        .putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_FULL)

    @Test
    @Config(shadows = [ForegroundDeniedShadow::class])
    fun backgroundRestartDenied_staysEnabledForNextLaunch() {
        preferences.setServiceEnabled(true)

        controller.get().onStartCommand(null, 0, 1)

        assertTrue(preferences.isServiceEnabled())
        assertFalse(ScreenTimeoutService.isManaging)
    }

    @Test
    @Config(shadows = [ForegroundOrderShadow::class])
    fun start_entersForegroundBeforeDoingOtherWork() {
        ForegroundOrderShadow.timeoutAtFirstCall = null

        send(null)

        // Android kills the app if this is late, for example while the device is busy booting
        assertEquals(30_000, ForegroundOrderShadow.timeoutAtFirstCall)
        assertEquals(60_000, systemTimeout())
    }

    @Implements(Service::class)
    class ForegroundOrderShadow : ShadowContextWrapper() {
        @Implementation
        @Suppress("UNUSED_PARAMETER")
        fun startForeground(id: Int, notification: Notification) {
            val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver
            timeoutAtFirstCall = timeoutAtFirstCall
                ?: Settings.System.getInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT)
        }

        companion object {
            var timeoutAtFirstCall: Int? = null
        }
    }

    /** Android refuses foreground starts for services it restarts in the background. */
    @Implements(Service::class)
    class ForegroundDeniedShadow : ShadowContextWrapper() {
        @Implementation
        @Suppress("UNUSED_PARAMETER")
        fun startForeground(id: Int, notification: Notification): Unit =
            throw ForegroundServiceStartNotAllowedException("denied")
    }

    private fun send(action: String?, startId: Int = 1) {
        controller.get().onStartCommand(
            Intent(app, ScreenTimeoutService::class.java).setAction(action), 0, startId
        )
    }

    private fun broadcast(action: String) {
        app.sendBroadcast(Intent(action))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun setSystemTimeout(ms: Int) {
        Settings.System.putInt(app.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, ms)
    }

    private fun systemTimeout() =
        Settings.System.getInt(app.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT)

    private fun notificationTitle(): String? =
        shadowOf(controller.get()).lastForegroundNotification
            ?.extras?.getString(Notification.EXTRA_TITLE)
}
