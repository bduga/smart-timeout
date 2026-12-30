package com.ljug.power_central.receiver

import android.app.Application
import android.app.ForegroundServiceStartNotAllowedException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ljug.power_central.data.SharedPrefsScreenTimeoutPreferences
import com.ljug.power_central.service.ScreenTimeoutService
import com.ljug.power_central.setCanWriteSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ScreenTimeoutReceiverTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val preferences = SharedPrefsScreenTimeoutPreferences(app)
    private val boot = Intent(Intent.ACTION_BOOT_COMPLETED)

    @Before
    fun setUp() {
        setCanWriteSettings(app, true)
        preferences.setServiceEnabled(true)
    }

    @Test
    fun boot_startsEnabledService() {
        ScreenTimeoutReceiver().onReceive(app, boot)

        assertEquals(ScreenTimeoutService::class.java.name, shadowOf(app).nextStartedService?.component?.className)
    }

    @Test
    fun boot_doesNotStartDisabledService() {
        preferences.setServiceEnabled(false)

        ScreenTimeoutReceiver().onReceive(app, boot)

        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun boot_whenAndroidRefusesTheStart_staysEnabledForNextLaunch() {
        val refusing = object : ContextWrapper(app) {
            override fun startForegroundService(service: Intent?): ComponentName? =
                throw ForegroundServiceStartNotAllowedException("denied")
        }

        ScreenTimeoutReceiver().onReceive(refusing as Context, boot)

        assertTrue(preferences.isServiceEnabled())
    }
}
