package com.ljug.power_central.data

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class PowerStateHelperTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun powerConnectedIntent_forcesIsChargingTrue() {
        val intent = Intent(Intent.ACTION_POWER_CONNECTED)
        val info = PowerStateHelper.getCurrentBatteryInfo(context, triggeredIntent = intent)

        assertTrue(info.isCharging)
        assertTrue(info.pluggedType != 0)
    }

    @Test
    fun powerDisconnectedIntent_forcesIsChargingFalseAndPluggedZero() {
        val intent = Intent(Intent.ACTION_POWER_DISCONNECTED)
        val info = PowerStateHelper.getCurrentBatteryInfo(context, triggeredIntent = intent)

        assertFalse(info.isCharging)
        assertEquals(0, info.pluggedType)
    }

    @Test
    fun batteryChangedIntent_withACPlug_returnsChargingTrueAndACType() {
        val intent = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_AC)
            putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
        }
        val info = PowerStateHelper.getCurrentBatteryInfo(context, triggeredIntent = intent)

        assertTrue(info.isCharging)
        assertEquals(BatteryManager.BATTERY_PLUGGED_AC, info.pluggedType)
    }

    @Test
    fun batteryChangedIntent_withPluggedACAndNotChargingStatus_stillRecognizedAsPluggedIn() {
        // Laptop / desktop mode bypass charging or battery preservation limit (e.g. 80%)
        val intent = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_AC)
            putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_NOT_CHARGING)
        }
        val info = PowerStateHelper.getCurrentBatteryInfo(context, triggeredIntent = intent)

        assertTrue(info.isCharging)
        assertEquals(BatteryManager.BATTERY_PLUGGED_AC, info.pluggedType)
    }

    @Test
    fun batteryChangedIntent_withUSBPlug_returnsChargingTrueAndUSBType() {
        val intent = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_USB)
            putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
        }
        val info = PowerStateHelper.getCurrentBatteryInfo(context, triggeredIntent = intent)

        assertTrue(info.isCharging)
        assertEquals(BatteryManager.BATTERY_PLUGGED_USB, info.pluggedType)
    }

    @Test
    fun batteryChangedIntent_unplugged_returnsOnBattery() {
        val intent = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            putExtra(BatteryManager.EXTRA_PLUGGED, 0)
            putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
        }
        val info = PowerStateHelper.getCurrentBatteryInfo(context, triggeredIntent = intent)

        assertFalse(info.isCharging)
        assertEquals(0, info.pluggedType)
    }

    @Test
    fun batteryChangedIntent_unpluggedButFull_returnsOnBattery() {
        val intent = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            putExtra(BatteryManager.EXTRA_PLUGGED, 0)
            putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_FULL)
        }

        assertFalse(PowerStateHelper.getCurrentBatteryInfo(context, triggeredIntent = intent).isCharging)
    }
}
