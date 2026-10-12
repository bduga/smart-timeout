package com.ljug.power_central.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ScreenTimeoutManagerTest {

    private lateinit var fakeSettingsAdapter: FakeSystemSettingsAdapter
    private lateinit var fakePreferences: FakeTimeoutPreferences
    private lateinit var manager: ScreenTimeoutManager

    @Before
    fun setUp() {
        fakeSettingsAdapter = FakeSystemSettingsAdapter(
            initialTimeout = 30_000, // 30s default
            canWrite = true
        )
        fakePreferences = FakeTimeoutPreferences(
            batteryTimeoutVal = 60_000,    // 1m
            chargingTimeoutVal = 600_000,  // 10m
            serviceEnabledVal = true
        )
        manager = ScreenTimeoutManager(fakeSettingsAdapter, fakePreferences)
    }

    @Test
    fun cachedStateLoop_cachesOriginalTimeoutBeforeWritingNewValue() {
        // Given initial system timeout of 30,000ms and no prior cache
        assertFalse(fakePreferences.hasInitialSystemTimeout())

        // When dynamic service starts / activates charging profile
        val success = manager.applyPowerProfile(isCharging = true, pluggedType = 1)

        assertTrue(success)
        // Verify original 30,000 was cached in preferences
        assertTrue(fakePreferences.hasInitialSystemTimeout())
        assertEquals(30_000, fakePreferences.getInitialSystemTimeout())

        // Verify charging timeout (600,000) was applied to system
        assertEquals(600_000, fakeSettingsAdapter.getScreenOffTimeout())
    }

    @Test
    fun standDown_restoresCachedInitialTimeout() {
        // Activate dynamic management and switch to charging
        manager.applyPowerProfile(isCharging = true, pluggedType = 1)
        assertEquals(600_000, fakeSettingsAdapter.getScreenOffTimeout())

        // When service stands down / stops
        val restored = manager.standDownAndRestore()

        assertTrue(restored)
        // System timeout must be restored back to original 30,000ms
        assertEquals(30_000, fakeSettingsAdapter.getScreenOffTimeout())
    }

    @Test
    fun revertToSystemDefaults_restoresSettingAndClearsCache() {
        // Activate dynamic management
        manager.applyPowerProfile(isCharging = true, pluggedType = 1)
        assertEquals(600_000, fakeSettingsAdapter.getScreenOffTimeout())
        assertTrue(fakePreferences.hasInitialSystemTimeout())

        // When user explicitly reverts to system defaults
        val reverted = manager.revertToSystemDefaults()

        assertTrue(reverted)
        assertEquals(30_000, fakeSettingsAdapter.getScreenOffTimeout())
        assertFalse(fakePreferences.hasInitialSystemTimeout())
        assertFalse(fakePreferences.isServiceEnabled())
    }

    @Test
    fun powerTransitions_switchesBetweenBatteryAndChargingProfiles() {
        // Disconnected (Battery)
        manager.applyPowerProfile(isCharging = false, pluggedType = 0)
        assertEquals(60_000, fakeSettingsAdapter.getScreenOffTimeout())

        // Connected (AC Charging)
        manager.applyPowerProfile(isCharging = true, pluggedType = 1)
        assertEquals(600_000, fakeSettingsAdapter.getScreenOffTimeout())

        // Disconnected again (Battery)
        manager.applyPowerProfile(isCharging = false, pluggedType = 0)
        assertEquals(60_000, fakeSettingsAdapter.getScreenOffTimeout())
    }

    @Test
    fun permissionDenied_doesNotAlterSystemTimeout() {
        fakeSettingsAdapter.canWrite = false

        val success = manager.applyPowerProfile(isCharging = true, pluggedType = 1)

        assertFalse(success)
        assertEquals(30_000, fakeSettingsAdapter.getScreenOffTimeout())
    }

    @Test
    fun stayOnWhilePluggedIn_detectedAsConflictWhenPluggedIn() {
        // Bit 1 = AC plugged in
        fakeSettingsAdapter.stayOnFlags = 1

        // On battery: no conflict
        val batteryConflict = manager.checkStayAwakeConflict(isCharging = false, pluggedType = 0)
        assertFalse(batteryConflict)

        // On AC charger: conflict detected
        val chargingConflict = manager.checkStayAwakeConflict(isCharging = true, pluggedType = 1)
        assertTrue(chargingConflict)
    }

    @Test
    fun powerSaveMode_detectedProperly() {
        fakeSettingsAdapter.isPowerSave = false
        assertFalse(manager.isPowerSaveActive())

        fakeSettingsAdapter.isPowerSave = true
        assertTrue(manager.isPowerSaveActive())
    }

    @Test
    fun powerSaveMode_appliesPowerSaveTimeoutWhenOnBattery() {
        fakePreferences.setPowerSaveTimeout(15_000)
        fakePreferences.setBatteryTimeout(60_000)
        fakeSettingsAdapter.isPowerSave = true

        manager.applyPowerProfile(isCharging = false, pluggedType = 0, isPowerSave = true)

        assertEquals(15_000, fakeSettingsAdapter.getScreenOffTimeout())
        assertEquals(ScreenTimeoutManager.PROFILE_POWER_SAVE, fakePreferences.getLastAppliedProfile())
    }

    @Test
    fun powerSaveModeDisabled_appliesBatteryTimeoutWhenOnBattery() {
        fakePreferences.setPowerSaveTimeout(15_000)
        fakePreferences.setBatteryTimeout(60_000)
        fakeSettingsAdapter.isPowerSave = false

        manager.applyPowerProfile(isCharging = false, pluggedType = 0, isPowerSave = false)

        assertEquals(60_000, fakeSettingsAdapter.getScreenOffTimeout())
        assertEquals(ScreenTimeoutManager.PROFILE_BATTERY, fakePreferences.getLastAppliedProfile())
    }

    @Test
    fun chargingMode_supersedesPowerSaveMode() {
        fakePreferences.setPowerSaveTimeout(15_000)
        fakePreferences.setChargingTimeout(600_000)
        fakeSettingsAdapter.isPowerSave = true

        manager.applyPowerProfile(isCharging = true, pluggedType = 1, isPowerSave = true)

        assertEquals(600_000, fakeSettingsAdapter.getScreenOffTimeout())
        assertEquals(ScreenTimeoutManager.PROFILE_CHARGING, fakePreferences.getLastAppliedProfile())
    }

    @Test
    fun timeoutOptions_debugBuildIncludes5Seconds() {
        val batteryDebug = TimeoutOption.getBatteryOptions(isDebug = true)
        val chargingDebug = TimeoutOption.getChargingOptions(isDebug = true)

        assertTrue(batteryDebug.any { it.timeoutMs == 5_000 })
        assertTrue(chargingDebug.any { it.timeoutMs == 5_000 })
        assertEquals(5_000, batteryDebug.first().timeoutMs)
        assertEquals(5_000, chargingDebug.first().timeoutMs)
    }

    @Test
    fun timeoutOptions_releaseBuildExcludes5Seconds() {
        val batteryRelease = TimeoutOption.getBatteryOptions(isDebug = false)
        val chargingRelease = TimeoutOption.getChargingOptions(isDebug = false)

        assertFalse(batteryRelease.any { it.timeoutMs == 5_000 })
        assertFalse(chargingRelease.any { it.timeoutMs == 5_000 })
    }

    @Test
    fun timeoutOptions_includes15MinInAllAnd30Min1HourInBattery() {
        val batteryOptions = TimeoutOption.getBatteryOptions(isDebug = false)
        val chargingOptions = TimeoutOption.getChargingOptions(isDebug = false)

        // 15 minutes (900,000ms) in both
        assertTrue(batteryOptions.any { it.timeoutMs == 900_000 })
        assertTrue(chargingOptions.any { it.timeoutMs == 900_000 })

        // 30 minutes (1,800,000ms) and 1 hour (3,600,000ms) in battery
        assertTrue(batteryOptions.any { it.timeoutMs == 1_800_000 })
        assertTrue(batteryOptions.any { it.timeoutMs == 3_600_000 })

        // charging still has 30 minutes and 1 hour
        assertTrue(chargingOptions.any { it.timeoutMs == 1_800_000 })
        assertTrue(chargingOptions.any { it.timeoutMs == 3_600_000 })
    }

    @Test
    fun actionLogging_recordsBaselineCaptureAndProfileApplication() {
        val fakeLogger = FakeActionLogRepository()
        val loggingManager = ScreenTimeoutManager(fakeSettingsAdapter, fakePreferences, fakeLogger)

        // Initial apply captures baseline and applies profile
        loggingManager.applyPowerProfile(
            isCharging = true,
            pluggedType = 1,
            actionDesc = "Timeout set to 10m",
            reasonDesc = "Power connected (AC)",
            baselineCaptureDesc = "Captured baseline timeout (30s)"
        )

        val logs = fakeLogger.getLogs()
        // Most recent first: [0] is Timeout set to 10m, [1] is Captured baseline timeout (30s)
        assertEquals(2, logs.size)
        assertEquals("Timeout set to 10m", logs[0].action)
        assertEquals("Power connected (AC)", logs[0].reason)
        assertEquals("Captured baseline timeout (30s)", logs[1].action)
    }

    @Test
    fun actionLogging_recordsStandDownAndRevert() {
        val fakeLogger = FakeActionLogRepository()
        val loggingManager = ScreenTimeoutManager(fakeSettingsAdapter, fakePreferences, fakeLogger)

        loggingManager.applyPowerProfile(isCharging = true, pluggedType = 1)
        fakeLogger.clearLogs()

        loggingManager.standDownAndRestore(
            actionDesc = "Restored baseline timeout (30s)",
            reasonDesc = "Dynamic management stood down"
        )
        val standDownLogs = fakeLogger.getLogs()
        assertEquals(1, standDownLogs.size)
        assertEquals("Restored baseline timeout (30s)", standDownLogs[0].action)
        assertEquals("Dynamic management stood down", standDownLogs[0].reason)

        fakeLogger.clearLogs()
        loggingManager.revertToSystemDefaults(
            actionDesc = "Reverted to baseline defaults",
            reasonDesc = "User requested revert"
        )
        val revertLogs = fakeLogger.getLogs()
        assertTrue(revertLogs.any { it.action == "Reverted to baseline defaults" })
    }
}
