package com.ljug.power_central.data

import android.app.Application
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ljug.power_central.domain.FakeActionLogRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class BatteryDiagnosticsTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val log = FakeActionLogRepository()
    private val diagnostics = BatteryDiagnostics(app, log)

    @After
    fun tearDown() = diagnostics.stop()

    @Test
    @Suppress("DEPRECATION")
    fun reading_showsClaimedAndLiveValuesSideBySide() {
        app.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_USB)
                .putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_FULL)
                .putExtra(BatteryManager.EXTRA_LEVEL, 98)
        )
        shadowOf(app.getSystemService(BatteryManager::class.java)).apply {
            setIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW, -850_000)
            setIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
        }

        val reading = diagnostics.reading()

        assertTrue(reading, reading.contains("Claimed: USB, full, 98%"))
        assertTrue(reading, reading.contains("Live: discharging, now -850 mA"))
    }

    @Test
    fun readsPeriodicallyOnlyWhileScreenIsOn() {
        diagnostics.start()
        broadcast(Intent.ACTION_SCREEN_ON)
        log.clearLogs()

        advance(minutes = 11)
        assertTrue("got ${log.getLogs().size}", log.getLogs().size >= 2)

        broadcast(Intent.ACTION_SCREEN_OFF)
        log.clearLogs()
        advance(minutes = 30)
        assertEquals(0, log.getLogs().size)
    }

    @Test
    fun wakeAndPlugEvents_areRecordedByName() {
        diagnostics.start()
        listOf(
            Intent.ACTION_SCREEN_ON to "Battery reading (screen on)",
            Intent.ACTION_SCREEN_OFF to "Battery reading (screen off)",
            Intent.ACTION_POWER_CONNECTED to "Battery reading (plugged in)",
            Intent.ACTION_POWER_DISCONNECTED to "Battery reading (unplugged)"
        ).forEach { (action, expected) ->
            broadcast(action)
            assertEquals(expected, log.getLogs().first().action)
        }
    }

    private fun broadcast(action: String) {
        app.sendBroadcast(Intent(action))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun advance(minutes: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(minutes))
}
