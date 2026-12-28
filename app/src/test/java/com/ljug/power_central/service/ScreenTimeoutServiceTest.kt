package com.ljug.power_central.service

import android.app.Application
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.Service
import android.content.Intent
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

        send("com.ljug.power_central.ACTION_REFRESH_NOTIFICATION", startId = 2)

        assertEquals(300_000, systemTimeout())
        assertEquals("Screen Timeout: 5m", notificationTitle())
    }

    @Test
    @Config(shadows = [ForegroundDeniedShadow::class])
    fun backgroundRestartDenied_staysEnabledForNextLaunch() {
        preferences.setServiceEnabled(true)

        controller.get().onStartCommand(null, 0, 1)

        assertTrue(preferences.isServiceEnabled())
        assertFalse(ScreenTimeoutService.isManaging)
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
