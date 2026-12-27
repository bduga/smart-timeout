package com.ljug.power_central.ui

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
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
    fun enabling_requestsNotificationPermissionAndLeavesApplyingToService() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.onNode(isToggleable()).performClick()

            scenario.onActivity {
                val requested = shadowOf(it).lastRequestedPermission?.requestedPermissions
                assertTrue(requested.orEmpty().contains(Manifest.permission.POST_NOTIFICATIONS))
            }
            val logged = SharedPrefsActionLogRepository(app).getLogs().map { it.action }
            assertEquals(listOf("Dynamic management enabled"), logged)
        }
    }
}
