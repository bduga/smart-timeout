package com.ljug.power_central.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ljug.power_central.data.SharedPrefsActionLogRepository
import com.ljug.power_central.data.SharedPrefsScreenTimeoutPreferences
import com.ljug.power_central.service.ScreenTimeoutService
import com.ljug.power_central.setCanWriteSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class MainActivityTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val preferences = SharedPrefsScreenTimeoutPreferences(app)

    @Before
    fun setUp() {
        setCanWriteSettings(app, true)
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        resetViewModelFactory()
    }

    /** The factory is a static singleton that would otherwise keep the first test's Application. */
    private fun resetViewModelFactory() {
        ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("sInstance")
            .apply { isAccessible = true }
            .set(null, null)
    }

    @Test
    fun opening_restartsServiceThatShouldBeRunning() {
        preferences.setServiceEnabled(true)

        ActivityScenario.launch(MainActivity::class.java).use {
            val started = shadowOf(app).nextStartedService
            assertEquals(ScreenTimeoutService::class.java.name, started?.component?.className)
        }
    }

    @Test
    fun opening_asksRunningServiceToRecheckPowerState() {
        preferences.setServiceEnabled(true)
        val service = Robolectric.buildService(ScreenTimeoutService::class.java, Intent()).create().startCommand(0, 1)

        launch {
            assertEquals(
                ScreenTimeoutService.ACTION_REFRESH,
                shadowOf(app).nextStartedService?.action
            )
        }
        service.destroy()
    }

    @Test
    fun opening_doesNotStartServiceWhenDisabled() {
        ActivityScenario.launch(MainActivity::class.java).use {
            assertNull(shadowOf(app).nextStartedService)
        }
    }

    @Test
    fun changingPreset_syncsServiceOnlyForActiveProfile() {
        preferences.setServiceEnabled(true)
        val viewModel = ScreenTimeoutViewModel(app)

        viewModel.setChargingTimeout(300_000)
        assertNull(shadowOf(app).nextStartedService)

        viewModel.setBatteryTimeout(300_000)
        assertEquals(
            ScreenTimeoutService.ACTION_SYNC_STATE,
            shadowOf(app).nextStartedService?.action
        )
    }

    @Test
    fun enabling_doesNotAskForNotificationsAndLeavesApplyingToService() {
        launch { scenario ->
            composeRule.onNodeWithTag("management_switch").performClick()

            scenario.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
            val logged = SharedPrefsActionLogRepository(app).getLogs().map { it.action }
            assertEquals(listOf("Dynamic management enabled"), logged)
        }
    }

    @Test
    fun manageNotification_withoutPermission_opensAppNotificationSettings() {
        launch { scenario ->
            composeRule.onNodeWithText(HIDDEN).assertExists()

            composeRule.onNodeWithText("Manage").performScrollTo().performClick()

            assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(app).nextStartedActivity?.action)
            scenario.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
        }
    }

    @Test
    fun manageNotification_withPermission_opensChannelSettings() {
        allowNotifications()
        launch {
            composeRule.onNodeWithText(VISIBLE).assertExists()

            composeRule.onNodeWithText("Manage").performScrollTo().performClick()

            assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, shadowOf(app).nextStartedActivity?.action)
        }
    }

    @Test
    fun allowingNotificationsInSettings_updatesStateAndShowsNotification() {
        preferences.setServiceEnabled(true)
        launch { scenario ->
            shadowOf(app).nextStartedService
            scenario.moveToState(Lifecycle.State.STARTED)
            allowNotifications()
            scenario.moveToState(Lifecycle.State.RESUMED)

            composeRule.onNodeWithText(VISIBLE).assertExists()
            assertEquals(
                ScreenTimeoutService.ACTION_REFRESH,
                shadowOf(app).nextStartedService?.action
            )
        }
    }

    @Test
    fun blockingNotificationsExternally_updatesState() {
        allowNotifications()
        launch {
            shadowOf(notificationManager).setNotificationsEnabled(false)
            app.sendBroadcast(Intent(NotificationManager.ACTION_APP_BLOCK_STATE_CHANGED))
            shadowOf(Looper.getMainLooper()).idle()

            composeRule.onNodeWithText(HIDDEN).assertExists()
        }
    }

    @Test
    fun blockingOnlyTheChannel_updatesState() {
        allowNotifications()
        launch {
            notificationManager.getNotificationChannel(ScreenTimeoutService.CHANNEL_ID).importance =
                NotificationManager.IMPORTANCE_NONE
            app.sendBroadcast(Intent(NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED))
            shadowOf(Looper.getMainLooper()).idle()

            composeRule.onNodeWithText(HIDDEN).assertExists()
        }
    }

    private val notificationManager = app.getSystemService(NotificationManager::class.java)

    private fun launch(block: (ActivityScenario<MainActivity>) -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use(block)

    private fun allowNotifications() =
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    private companion object {
        const val VISIBLE = "Allowed • Shown while Dynamic Management is on"
        const val HIDDEN = "Blocked • Timeouts still change automatically"
    }
}
